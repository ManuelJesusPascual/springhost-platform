package com.springhost.api.repositories;

import com.springhost.api.entities.App;
import com.springhost.api.entities.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface AppRepository extends JpaRepository<App, UUID> {
    List<App> findByUser(User user);
    Optional<App> findBySubdomain(String subdomain);
    boolean existsBySubdomain(String subdomain);
    long countByUser(User user);
}