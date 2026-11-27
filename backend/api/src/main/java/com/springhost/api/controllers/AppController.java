package com.springhost.api.controllers;

import com.springhost.api.dtos.AppResponse;
import com.springhost.api.dtos.DeployRequest;
import com.springhost.api.services.AppService;
import com.springhost.api.services.DeploymentService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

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
    public List<AppResponse> listApps(@AuthenticationPrincipal UserDetails user) {
        return appService.listApps(user.getUsername());
    }

    /** 202 Accepted: the build continues in the background, poll GET /api/apps/{id} for the status. */
    @PostMapping
    public ResponseEntity<AppResponse> deployApp(@AuthenticationPrincipal UserDetails user,
                                                 @Valid @RequestBody DeployRequest request) {
        return ResponseEntity.accepted().body(appService.deployApp(user.getUsername(), request));
    }

    @GetMapping("/{id}")
    public AppResponse getApp(@AuthenticationPrincipal UserDetails user, @PathVariable UUID id) {
        return appService.getApp(user.getUsername(), id);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteApp(@AuthenticationPrincipal UserDetails user, @PathVariable UUID id) {
        appService.deleteApp(user.getUsername(), id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/start")
    public ResponseEntity<Void> startApp(@AuthenticationPrincipal UserDetails user, @PathVariable UUID id) {
        return manage("start", user, id);
    }

    @PostMapping("/{id}/stop")
    public ResponseEntity<Void> stopApp(@AuthenticationPrincipal UserDetails user, @PathVariable UUID id) {
        return manage("stop", user, id);
    }

    @PostMapping("/{id}/restart")
    public ResponseEntity<Void> restartApp(@AuthenticationPrincipal UserDetails user, @PathVariable UUID id) {
        return manage("restart", user, id);
    }

    private ResponseEntity<Void> manage(String command, UserDetails user, UUID id) {
        deploymentService.manage(command, appService.getManageableApp(user.getUsername(), id));
        return ResponseEntity.ok().build();
    }
}
