package com.springhost.api.services;

import com.springhost.api.dtos.AppResponse;
import com.springhost.api.dtos.DeployRequest;
import com.springhost.api.entities.App;
import com.springhost.api.entities.User;
import com.springhost.api.exceptions.BadRequestException;
import com.springhost.api.exceptions.NotFoundException;
import com.springhost.api.repositories.AppRepository;
import com.springhost.api.repositories.UserRepository;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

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
        Optional<User> user = userRepository.findByEmail(userEmail);
        if (user.isPresent()) {
            return appRepository.findByUser(user.get())
                    .stream()
                    .map(this::mapToResponse)
                    .collect(Collectors.toList());
        } else {
            throw new NotFoundException("User not found");
        }

    }

    // Deploy nueva app
    public AppResponse deployApp(String userEmail, DeployRequest request) {
        // Validar subdomain único
        if (appRepository.existsBySubdomain(request.getSubdomain())) {
            throw new BadRequestException("Subdomain already taken");
        }

        // Validar git URL simple
        if (!request.getGitUrl().startsWith("https://") && !request.getGitUrl().startsWith("git@")) {
            throw new BadRequestException("Invalid Git URL");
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
        app.setStatus("PENDING");
        app.setUser(user);

        appRepository.save(app);

        try {
            deploymentService.deploy(app); // Ejecuta deploy.sh
        } catch (Exception e) {
            app.setStatus("FAILED");
            appRepository.save(app);
            e.printStackTrace();
        }

        return mapToResponse(app);
    }

    private String generateContainerName() {
        long timestamp = System.currentTimeMillis() / 1000;
        int random = (int) (Math.random() * 9000) + 1000;
        return "app-" + timestamp + "-" + random;
    }

    // Obtener app por id
    public AppResponse getApp(String userEmail, UUID appId) {
        App app = appRepository.findById(appId)
                .orElseThrow(() -> new NotFoundException("App not found"));

        User user = userRepository.findByEmail(userEmail).orElseThrow(() -> new NotFoundException("User not found"));
        if (!app.getUser().getId().equals(user.getId())) {
            throw new BadRequestException("Unauthorized");
        }

        return mapToResponse(app);
    }

    // Eliminar app
    public void deleteApp(String userEmail, UUID appId) {
        App app = appRepository.findById(appId)
                .orElseThrow(() -> new NotFoundException("App not found"));

        User user = userRepository.findByEmail(userEmail)
                .orElseThrow(() -> new NotFoundException("User not found"));
        if (!app.getUser().getId().equals(user.getId())) {
            throw new BadRequestException("Unauthorized");
        }

        //appRepository.delete(app);
        try {
            deploymentService.manage("delete",app);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private AppResponse mapToResponse(App app) {
        return new AppResponse(
                app.getId(),
                app.getSubdomain(),
                app.getStatus(),
                app.getDeployedAt()
        );
    }

    public App getAppEntity(String userEmail, UUID appId) {
        App app = appRepository.findById(appId)
                .orElseThrow(() -> new NotFoundException("App not found"));
        User user = userRepository.findByEmail(userEmail)
                .orElseThrow(() -> new NotFoundException("User not found"));

        if (!app.getUser().getId().equals(user.getId())) {
            throw new BadRequestException("Unauthorized: This app does not belong to the user");
        }

        return app;
    }
}
