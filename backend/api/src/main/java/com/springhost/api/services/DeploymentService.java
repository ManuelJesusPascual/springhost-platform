package com.springhost.api.services;

import com.springhost.api.entities.App;
import com.springhost.api.repositories.AppRepository;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.InputStreamReader;

@Service
public class DeploymentService {

    private final AppRepository appRepository;

    public DeploymentService(AppRepository appRepository) {
        this.appRepository = appRepository;
    }

    // Arguments are passed as a list, never through a shell string, so they cannot inject commands.
    // Ejecuta deploy.sh
    public void deploy(App app) throws Exception {
        String subdomain = app.getSubdomain();
        String containerName = app.getContainerName();
        ProcessBuilder pb = new ProcessBuilder(
                "bash",
                "./deploy.sh", //TODO: Cambiar todas las rutas de dentro de este script para linux
                app.getGitUrl(),
                app.getGitBranch(),
                subdomain,
                containerName
        );
        pb.directory(new java.io.File("../../deployment"));
        pb.redirectErrorStream(true);
        Process process = pb.start();

        // Leer output en tiempo real
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
            String line;
            while ((line = reader.readLine()) != null) {
                System.out.println(line);
            }
        }

        int exitCode = process.waitFor();
        if (exitCode != 0) {
            app.setStatus("FAILED");
        } else {
            app.setStatus("DEPLOYED");
        }

        appRepository.save(app);
    }

    // Ejecuta manage.sh con subcomandos: start, stop, restart, delete
    public void manage(String command, App app) throws Exception {
        ProcessBuilder pb = new ProcessBuilder(
                "bash",
                "./manage.sh",
                command,
                app.getSubdomain()
        );
        pb.directory(new java.io.File("../../deployment"));
        pb.redirectErrorStream(true);
        Process process = pb.start();

        try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
            String line;
            while ((line = reader.readLine()) != null) {
                System.out.println(line);
            }
        }

        int exitCode = process.waitFor();
        if (exitCode != 0) {
            app.setStatus("FAILED");
        } else {
            switch (command) {
                case "start" -> app.setStatus("RUNNING");
                case "stop" -> app.setStatus("STOPPED");
                case "restart" -> app.setStatus("RUNNING");
                case "delete" -> app.setStatus("DELETED");
            }
        }

        appRepository.save(app);
    }

    // Obtener logs (stream en tiempo real)
    public void logs(App app) throws Exception {
        ProcessBuilder pb = new ProcessBuilder(
                "bash",
                "./manage.sh",
                "logs",
                app.getSubdomain()
        );
        pb.redirectErrorStream(true);
        Process process = pb.start();

        try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
            String line;
            while ((line = reader.readLine()) != null) {
                System.out.println(line);
            }
        }

        process.waitFor();
    }
}
