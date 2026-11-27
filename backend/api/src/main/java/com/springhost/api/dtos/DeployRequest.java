package com.springhost.api.dtos;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * These values end up as arguments of deploy.sh (git clone, file paths, Nginx config),
 * so they are restricted to safe character sets here and checked again in the script.
 */
public record DeployRequest(
        /** Public HTTPS repository URL. No credentials, query strings or whitespace. */
        @NotBlank
        @Size(max = 500)
        @Pattern(regexp = "^https://[A-Za-z0-9.-]+(:[0-9]{1,5})?/[A-Za-z0-9._~/-]+$",
                message = "must be an https:// Git repository URL without credentials or query parameters")
        String gitUrl,

        /** Git branch name. Cannot start with '-' (it would be read as a git option) or contain '..'. */
        @NotBlank
        @Size(max = 100)
        @Pattern(regexp = "^(?!.*\\.\\.)[A-Za-z0-9_][A-Za-z0-9._/-]*$",
                message = "must be a valid branch name")
        String branch,

        /** DNS label: lowercase letters, digits and hyphens, no leading or trailing hyphen. */
        @NotBlank
        @Pattern(regexp = "^[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?$",
                message = "must be a DNS label: lowercase letters, digits and hyphens (max 63)")
        String subdomain
) {}
