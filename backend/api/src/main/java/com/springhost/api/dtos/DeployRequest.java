package com.springhost.api.dtos;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class DeployRequest {
    @NotBlank
    private String gitUrl;

    @NotBlank
    private String branch;

    @NotBlank
    private String subdomain;
}
