package com.springhost.api;

import com.jayway.jsonpath.JsonPath;
import com.springhost.api.entities.AppStatus;
import com.springhost.api.repositories.AppRepository;
import com.springhost.api.services.DeploymentService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Full stack against a real PostgreSQL (Flyway migrations, security, validation, error mapping).
 * DeploymentService is mocked so no scripts, Docker or Git are needed.
 */
@SpringBootTest(properties = "jwt.secret=integration-test-secret-at-least-32-bytes")
@AutoConfigureMockMvc
@Testcontainers
class ApiIntegrationTest {

    private static final String PETCLINIC = "https://github.com/spring-projects/spring-petclinic";

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @Autowired
    MockMvc mvc;

    @Autowired
    AppRepository appRepository;

    @MockitoBean
    DeploymentService deploymentService;

    @Test
    void registerLoginAndAuthErrors() throws Exception {
        register("auth@example.com").andExpect(status().isOk()).andExpect(jsonPath("$.token").isNotEmpty());
        register("auth@example.com").andExpect(status().isConflict());

        postJson("/api/auth/register", """
                {"email":"not-an-email","password":"short","confirmPassword":"short"}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.email").exists())
                .andExpect(jsonPath("$.errors.password").exists());

        postJson("/api/auth/login", """
                {"email":"auth@example.com","password":"wrong-password"}""")
                .andExpect(status().isUnauthorized());
        postJson("/api/auth/login", """
                {"email":"auth@example.com","password":"password123"}""")
                .andExpect(status().isOk());

        mvc.perform(get("/api/apps")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/apps").header("Authorization", "Bearer not-a-jwt")).andExpect(status().isUnauthorized());
    }

    @Test
    void appLifecycle() throws Exception {
        String owner = token("owner@example.com");
        String stranger = token("stranger@example.com");

        String body = deploy(owner, PETCLINIC, "main", "lifecycle")
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("DEPLOYING"))
                .andReturn().getResponse().getContentAsString();
        UUID id = UUID.fromString(JsonPath.read(body, "$.id"));
        verify(deploymentService).deploy(any());

        deploy(owner, PETCLINIC, "main", "lifecycle").andExpect(status().isConflict());

        mvc.perform(get("/api/apps").header("Authorization", owner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].subdomain").value("lifecycle"));
        mvc.perform(get("/api/apps/" + id).header("Authorization", stranger)).andExpect(status().isNotFound());
        mvc.perform(get("/api/apps").header("Authorization", stranger)).andExpect(jsonPath("$").isEmpty());

        // Still deploying: management actions would race with deploy.sh
        mvc.perform(delete("/api/apps/" + id).header("Authorization", owner)).andExpect(status().isConflict());

        appRepository.updateStatus(id, AppStatus.RUNNING);
        mvc.perform(delete("/api/apps/" + id).header("Authorization", stranger)).andExpect(status().isNotFound());
        mvc.perform(delete("/api/apps/" + id).header("Authorization", owner)).andExpect(status().isNoContent());
        mvc.perform(get("/api/apps/" + id).header("Authorization", owner)).andExpect(status().isNotFound());

        // The subdomain is free again
        deploy(owner, PETCLINIC, "main", "lifecycle").andExpect(status().isAccepted());
    }

    @Test
    void deployRejectsUnsafeInput() throws Exception {
        String token = token("input@example.com");

        deploy(token, "http://github.com/a/b", "main", "app").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.gitUrl").exists());
        deploy(token, PETCLINIC, "--upload-pack=touch /tmp/pwned", "app").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.branch").exists());
        deploy(token, PETCLINIC, "main", "../../etc").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.subdomain").exists());
        mvc.perform(get("/api/apps/not-a-uuid").header("Authorization", token)).andExpect(status().isBadRequest());
    }

    private ResultActions register(String email) throws Exception {
        return postJson("/api/auth/register", """
                {"email":"%s","password":"password123","confirmPassword":"password123"}""".formatted(email));
    }

    private String token(String email) throws Exception {
        String body = register(email).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(body, "$.token");
    }

    private ResultActions deploy(String token, String gitUrl, String branch, String subdomain) throws Exception {
        return mvc.perform(post("/api/apps")
                .header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"gitUrl":"%s","branch":"%s","subdomain":"%s"}""".formatted(gitUrl, branch, subdomain)));
    }

    private ResultActions postJson(String url, String json) throws Exception {
        return mvc.perform(post(url)
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }
}
