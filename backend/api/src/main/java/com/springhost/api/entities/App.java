package com.springhost.api.entities;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "apps")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class App {
    
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;
    
    @Column(nullable = false)
    private String appName;
    
    @Column(unique = true, nullable = false)
    private String subdomain;
    
    @Column(nullable = false)
    private String containerName;
    
    @Column(nullable = false, columnDefinition = "TEXT")
    private String gitUrl;
    
    @Column(nullable = false)
    private String gitBranch = "main";
    
    private String javaVersion;
    
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private AppStatus status = AppStatus.DEPLOYING;
    
    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private LocalDateTime deployedAt;
    
    @UpdateTimestamp
    private LocalDateTime updatedAt;
}