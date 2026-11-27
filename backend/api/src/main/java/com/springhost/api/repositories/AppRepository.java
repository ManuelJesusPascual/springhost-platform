package com.springhost.api.repositories;

import com.springhost.api.entities.App;
import com.springhost.api.entities.AppStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface AppRepository extends JpaRepository<App, UUID> {
    List<App> findByUserEmail(String email);
    Optional<App> findByIdAndUserEmail(UUID id, String email);
    boolean existsBySubdomain(String subdomain);

    /** Updates only the status, and does nothing if the app was deleted meanwhile. */
    @Modifying
    @Transactional
    @Query("update App a set a.status = :status, a.updatedAt = CURRENT_TIMESTAMP where a.id = :id")
    int updateStatus(@Param("id") UUID id, @Param("status") AppStatus status);
}
