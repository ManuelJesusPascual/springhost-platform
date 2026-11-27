package com.springhost.api.dtos;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.UUID;

@Data
@AllArgsConstructor
public class AppResponse {
    private UUID id;
    private String subdomain;
    private String status;
    private LocalDateTime createdAt;
}
