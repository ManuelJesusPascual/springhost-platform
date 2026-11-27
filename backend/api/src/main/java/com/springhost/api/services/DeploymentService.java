package com.springhost.api.services;

import com.springhost.api.entities.App;
import com.springhost.api.entities.AppStatus;
import com.springhost.api.exceptions.DeploymentException;
import com.springhost.api.repositories.AppRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;

/** Runs the bash scripts in deployment/ that drive Docker and Nginx. */
@Service
public class DeploymentService {

    private static final Logger log = LoggerFactory.getLogger(DeploymentService.class);

    private final AppRepository appRepository;
    private final File scriptsDir;

    public DeploymentService(AppRepository appRepository,
                             @Value("${springhost.deployment-dir}") String scriptsDir) {
        this.appRepository = appRepository;
        this.scriptsDir = new File(scriptsDir);
    }

    /**
     * Clones, builds and starts the app in a background thread (it takes minutes),
     * then moves it from DEPLOYING to RUNNING or FAILED.
     */
    @Async
    public void deploy(App app) {
        boolean ok;
        try {
            ok = runScript("deploy.sh",
                    app.getGitUrl(), app.getGitBranch(), app.getSubdomain(), app.getContainerName());
        } catch (DeploymentException e) {
            ok = false;
        }
        appRepository.updateStatus(app.getId(), ok ? AppStatus.RUNNING : AppStatus.FAILED);
    }

    /** start, stop or restart. Throws DeploymentException if the script fails. */
    public void manage(String command, App app) {
        AppStatus newStatus = switch (command) {
            case "start", "restart" -> AppStatus.RUNNING;
            case "stop" -> AppStatus.STOPPED;
            default -> throw new IllegalArgumentException("Unknown command: " + command);
        };
        if (!runScript("manage.sh", command, app.getSubdomain())) {
            throw new DeploymentException("Failed to " + command + " app " + app.getSubdomain());
        }
        app.setStatus(newStatus);
        appRepository.save(app);
    }

    /** Removes the container, image, cloned code and Nginx config. The caller deletes the database row. */
    public void delete(App app) {
        if (!runScript("manage.sh", "delete", app.getSubdomain())) {
            throw new DeploymentException("Failed to delete app " + app.getSubdomain());
        }
    }

    /**
     * Runs a script and returns true if it exits with 0. Arguments are passed to ProcessBuilder
     * as a list, never through a shell string, so they cannot inject extra commands.
     */
    private boolean runScript(String script, String... args) {
        List<String> command = new ArrayList<>(List.of("bash", "./" + script));
        command.addAll(List.of(args));

        ProcessBuilder pb = new ProcessBuilder(command)
                .directory(scriptsDir)
                .redirectErrorStream(true);
        try {
            Process process = pb.start();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    log.info("[{}] {}", script, line);
                }
            }
            return process.waitFor() == 0;
        } catch (IOException e) {
            throw new DeploymentException("Could not run " + script + ": " + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new DeploymentException(script + " was interrupted");
        }
    }
}
