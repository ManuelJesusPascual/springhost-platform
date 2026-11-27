package com.springhost.api.dtos;

import com.springhost.api.entities.AppStatus;

import java.time.LocalDateTime;
import java.util.UUID;

public record AppResponse(
        UUID id,
        String subdomain,
        String gitUrl,
        String branch,
        AppStatus status,
        LocalDateTime deployedAt
) {}
