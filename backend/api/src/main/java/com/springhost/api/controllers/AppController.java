package com.springhost.api.controllers;

import com.springhost.api.dtos.AppResponse;
import com.springhost.api.dtos.DeployRequest;
import com.springhost.api.entities.App;
import com.springhost.api.services.AppService;
import com.springhost.api.services.DeploymentService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/apps")
public class AppController {

    private final AppService appService;
    private final DeploymentService deploymentService;

    public AppController(AppService appService, DeploymentService deploymentService) {
        this.appService = appService;
        this.deploymentService = deploymentService;
    }

    @GetMapping
    public ResponseEntity<List<AppResponse>> listApps(
            @AuthenticationPrincipal UserDetails user) {
        return ResponseEntity.ok(
                appService.listApps(user.getUsername()) // Si usas email, necesitaríamos mapear
        );
    }

    @PostMapping
    public ResponseEntity<AppResponse> deployApp(
            @AuthenticationPrincipal UserDetails user,
            @Valid @RequestBody DeployRequest request) {

        // 202: the build continues in the background, poll GET /api/apps/{id} for the status
        AppResponse response = appService.deployApp(user.getUsername(), request);
        return ResponseEntity.accepted().body(response);
    }

    @GetMapping("/{id}")
    public ResponseEntity<AppResponse> getApp(
            @AuthenticationPrincipal UserDetails user,
            @PathVariable UUID id) {

        AppResponse response = appService.getApp(user.getUsername(), id);
        return ResponseEntity.ok(response);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteApp(
            @AuthenticationPrincipal UserDetails user,
            @PathVariable UUID id) {

        appService.deleteApp(user.getUsername(), id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/start")
    public ResponseEntity<Void> startApp(@AuthenticationPrincipal UserDetails user, @PathVariable UUID id) {
        App app = appService.getManageableApp(user.getUsername(), id);
        deploymentService.manage("start", app);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/{id}/stop")
    public ResponseEntity<Void> stopApp(@AuthenticationPrincipal UserDetails user, @PathVariable UUID id) {
        App app = appService.getManageableApp(user.getUsername(), id);
        deploymentService.manage("stop", app);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/{id}/restart")
    public ResponseEntity<Void> restartApp(@AuthenticationPrincipal UserDetails user, @PathVariable UUID id) {
        App app = appService.getManageableApp(user.getUsername(), id);
        deploymentService.manage("restart", app);
        return ResponseEntity.ok().build();
    }

}
