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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

@Service
public class AppService {

    private static final Logger log = LoggerFactory.getLogger(AppService.class);

    private final AppRepository appRepository;
    private final UserRepository userRepository;
    private final DeploymentService deploymentService;

    public AppService(AppRepository appRepository, UserRepository userRepository, DeploymentService deploymentService) {
        this.appRepository = appRepository;
        this.userRepository = userRepository;
        this.deploymentService = deploymentService;
    }

    public List<AppResponse> listApps(String userEmail) {
        return appRepository.findByUserEmail(userEmail).stream()
                .map(AppService::toResponse)
                .toList();
    }

    /** Saves the app as DEPLOYING and starts the build in the background. */
    public AppResponse deployApp(String userEmail, DeployRequest request) {
        if (appRepository.existsBySubdomain(request.subdomain())) {
            throw new ConflictException("Subdomain already taken");
        }

        User user = userRepository.findByEmail(userEmail)
                .orElseThrow(() -> new NotFoundException("User not found"));

        App app = new App();
        app.setAppName(request.subdomain());
        app.setSubdomain(request.subdomain());
        app.setContainerName(generateContainerName());
        app.setGitUrl(request.gitUrl());
        app.setGitBranch(request.branch());
        app.setStatus(AppStatus.DEPLOYING);
        app.setUser(user);

        // Not @Transactional on purpose: the row must be committed before the async deploy starts
        appRepository.save(app);
        log.info("Deploying app {} ({}) for {}", app.getSubdomain(), app.getContainerName(), userEmail);
        deploymentService.deploy(app);

        return toResponse(app);
    }

    public AppResponse getApp(String userEmail, UUID appId) {
        return toResponse(getAppEntity(userEmail, appId));
    }

    public void deleteApp(String userEmail, UUID appId) {
        App app = getManageableApp(userEmail, appId);
        deploymentService.delete(app);
        appRepository.delete(app);
        log.info("Deleted app {}", app.getSubdomain());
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

    private static String generateContainerName() {
        long timestamp = System.currentTimeMillis() / 1000;
        int random = ThreadLocalRandom.current().nextInt(1000, 10000);
        return "app-" + timestamp + "-" + random;
    }

    private static AppResponse toResponse(App app) {
        return new AppResponse(
                app.getId(),
                app.getSubdomain(),
                app.getGitUrl(),
                app.getGitBranch(),
                app.getStatus(),
                app.getDeployedAt()
        );
    }
}
