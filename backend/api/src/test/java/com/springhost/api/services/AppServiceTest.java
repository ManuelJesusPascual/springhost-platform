package com.springhost.api.services;

import com.springhost.api.dtos.AppResponse;
import com.springhost.api.dtos.DeployRequest;
import com.springhost.api.entities.App;
import com.springhost.api.entities.AppStatus;
import com.springhost.api.entities.User;
import com.springhost.api.exceptions.ConflictException;
import com.springhost.api.exceptions.DeploymentException;
import com.springhost.api.exceptions.NotFoundException;
import com.springhost.api.repositories.AppRepository;
import com.springhost.api.repositories.UserRepository;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class AppServiceTest {

    private static final String EMAIL = "ana@example.com";
    private static final DeployRequest REQUEST =
            new DeployRequest("https://github.com/spring-projects/spring-petclinic", "main", "petclinic");

    private final AppRepository appRepository = mock(AppRepository.class);
    private final UserRepository userRepository = mock(UserRepository.class);
    private final DeploymentService deploymentService = mock(DeploymentService.class);
    private final AppService appService = new AppService(appRepository, userRepository, deploymentService);

    @Test
    void deploySavesAppAsDeployingAndStartsDeployment() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(new User()));

        AppResponse response = appService.deployApp(EMAIL, REQUEST);

        assertThat(response.status()).isEqualTo(AppStatus.DEPLOYING);
        assertThat(response.subdomain()).isEqualTo("petclinic");
        var inOrder = inOrder(appRepository, deploymentService);
        inOrder.verify(appRepository).save(argThat(app -> app.getContainerName().matches("app-\\d+-\\d{4}")));
        inOrder.verify(deploymentService).deploy(any(App.class));
    }

    @Test
    void deployRejectsTakenSubdomain() {
        when(appRepository.existsBySubdomain("petclinic")).thenReturn(true);

        assertThatThrownBy(() -> appService.deployApp(EMAIL, REQUEST)).isInstanceOf(ConflictException.class);
        verifyNoInteractions(deploymentService);
    }

    @Test
    void appOfAnotherUserIsNotFound() {
        UUID id = UUID.randomUUID();
        when(appRepository.findByIdAndUserEmail(id, EMAIL)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> appService.getApp(EMAIL, id)).isInstanceOf(NotFoundException.class);
    }

    @Test
    void deleteRemovesContainersThenRow() {
        App app = app(AppStatus.RUNNING);

        appService.deleteApp(EMAIL, app.getId());

        var inOrder = inOrder(deploymentService, appRepository);
        inOrder.verify(deploymentService).delete(app);
        inOrder.verify(appRepository).delete(app);
    }

    @Test
    void deleteKeepsRowWhenScriptFails() {
        App app = app(AppStatus.RUNNING);
        doThrow(new DeploymentException("boom")).when(deploymentService).delete(app);

        assertThatThrownBy(() -> appService.deleteApp(EMAIL, app.getId())).isInstanceOf(DeploymentException.class);
        verify(appRepository, never()).delete(any(App.class));
    }

    @Test
    void appCannotBeManagedWhileDeploying() {
        App app = app(AppStatus.DEPLOYING);

        assertThatThrownBy(() -> appService.deleteApp(EMAIL, app.getId())).isInstanceOf(ConflictException.class);
        verifyNoInteractions(deploymentService);
    }

    private App app(AppStatus status) {
        App app = new App();
        app.setId(UUID.randomUUID());
        app.setSubdomain("petclinic");
        app.setStatus(status);
        when(appRepository.findByIdAndUserEmail(app.getId(), EMAIL)).thenReturn(Optional.of(app));
        return app;
    }
}
