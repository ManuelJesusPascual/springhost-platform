package com.springhost.api.dtos;

import com.springhost.api.entities.AppStatus;
import lombok.AllArgsConstructor;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.UUID;

@Data
@AllArgsConstructor
public class AppResponse {
    private UUID id;
    private String subdomain;
    private AppStatus status;
    private LocalDateTime createdAt;
}
