package com.springhost.api.repositories;

import com.springhost.api.entities.App;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface AppRepository extends JpaRepository<App, UUID> {
    List<App> findByUserEmail(String email);
    Optional<App> findByIdAndUserEmail(UUID id, String email);
    boolean existsBySubdomain(String subdomain);
}
