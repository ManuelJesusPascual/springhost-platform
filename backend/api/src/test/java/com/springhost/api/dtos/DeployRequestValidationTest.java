package com.springhost.api.dtos;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** The validated values are passed to deploy.sh, so these cases guard against injection. */
class DeployRequestValidationTest {

    private static final String URL = "https://github.com/spring-projects/spring-petclinic";
    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    @Test
    void acceptsValidRequest() {
        assertThat(violations(new DeployRequest(URL, "feature/new-ui", "petclinic-2"))).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "http://github.com/a/b",              // plain http
            "git@github.com:a/b.git",             // ssh
            "https://user:pass@github.com/a/b",   // credentials
            "https://github.com/a/b?x=1",         // query string
            "https://github.com/a/b;rm -rf /",    // shell metacharacters
            "file:///etc/passwd"
    })
    void rejectsUnsafeGitUrls(String gitUrl) {
        assertThat(violations(new DeployRequest(gitUrl, "main", "app"))).extracting("propertyPath").asString()
                .contains("gitUrl");
    }

    @ParameterizedTest
    @ValueSource(strings = {"--upload-pack=touch /tmp/x", "-b", "main..dev", "main branch", "main;ls"})
    void rejectsUnsafeBranches(String branch) {
        assertThat(violations(new DeployRequest(URL, branch, "app"))).extracting("propertyPath").asString()
                .contains("branch");
    }

    @ParameterizedTest
    @ValueSource(strings = {"../../etc", "My-App", "-app", "app-", "app.localhost", "a_b",
            "a234567890123456789012345678901234567890123456789012345678901234"})
    void rejectsInvalidSubdomains(String subdomain) {
        assertThat(violations(new DeployRequest(URL, "main", subdomain))).extracting("propertyPath").asString()
                .contains("subdomain");
    }

    private Set<ConstraintViolation<DeployRequest>> violations(DeployRequest request) {
        return validator.validate(request);
    }
}
