package com.springhost.api.services;

import com.springhost.api.dtos.AppResponse;
import com.springhost.api.dtos.DeployRequest;
import com.springhost.api.entities.App;
import com.springhost.api.entities.AppStatus;
import com.springhost.api.entities.User;
import com.springhost.api.exceptions.ConflictException;
import com.springhost.api.exceptions.NotFoundException;
import com.springhost.api.repositories.AppRepository;
import com.springhost.api.repositories.UserRepository;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

@Service
public class AppService {

    private final AppRepository appRepository;
    private final UserRepository userRepository;
    private final DeploymentService deploymentService;

    public AppService(AppRepository appRepository, UserRepository userRepository, DeploymentService deploymentService) {
        this.appRepository = appRepository;
        this.userRepository = userRepository;
        this.deploymentService = deploymentService;
    }

    // Listar apps de un usuario
    public List<AppResponse> listApps(String userEmail) {
        return appRepository.findByUserEmail(userEmail)
                .stream()
                .map(this::mapToResponse)
                .toList();
    }

    // Deploy nueva app
    public AppResponse deployApp(String userEmail, DeployRequest request) {
        // Validar subdomain único
        if (appRepository.existsBySubdomain(request.getSubdomain())) {
            throw new ConflictException("Subdomain already taken");
        }

        User user = userRepository.findByEmail(userEmail)
                .orElseThrow(() -> new NotFoundException("User not found"));

        String containerName = generateContainerName();

        App app = new App();
        app.setAppName(request.getSubdomain());
        app.setSubdomain(request.getSubdomain());
        app.setContainerName(containerName);
        app.setGitUrl(request.getGitUrl());
        app.setGitBranch(request.getBranch());
        app.setStatus(AppStatus.DEPLOYING);
        app.setUser(user);

        // Not @Transactional on purpose: the row must be committed before the async deploy starts
        appRepository.save(app);
        deploymentService.deploy(app);

        return mapToResponse(app);
    }

    private String generateContainerName() {
        long timestamp = System.currentTimeMillis() / 1000;
        int random = (int) (Math.random() * 9000) + 1000;
        return "app-" + timestamp + "-" + random;
    }

    // Obtener app por id
    public AppResponse getApp(String userEmail, UUID appId) {
        return mapToResponse(getAppEntity(userEmail, appId));
    }

    // Eliminar app
    public void deleteApp(String userEmail, UUID appId) {
        App app = getManageableApp(userEmail, appId);

        deploymentService.delete(app);
        appRepository.delete(app);
    }

    private AppResponse mapToResponse(App app) {
        return new AppResponse(
                app.getId(),
                app.getSubdomain(),
                app.getStatus(),
                app.getDeployedAt()
        );
    }

    /** Start, stop, restart and delete would race with deploy.sh while it is still running. */
    public App getManageableApp(String userEmail, UUID appId) {
        App app = getAppEntity(userEmail, appId);
        if (app.getStatus() == AppStatus.DEPLOYING) {
            throw new ConflictException("App is still deploying");
        }
        return app;
    }

    /** Apps owned by someone else return 404, so their existence is not revealed. */
    public App getAppEntity(String userEmail, UUID appId) {
        return appRepository.findByIdAndUserEmail(appId, userEmail)
                .orElseThrow(() -> new NotFoundException("App not found"));
    }
}
