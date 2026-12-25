package com.shiftmanager.auth;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface PasswordResetRepository extends JpaRepository<PasswordReset, Long> {
    @Query("select r from PasswordReset r join fetch r.user where r.tokenHash = :tokenHash")
    Optional<PasswordReset> findByTokenHash(String tokenHash);

    @Query("select r from PasswordReset r where r.user.id = :userId and r.usedAt is null and r.revokedAt is null")
    List<PasswordReset> findOpenByUser(Long userId);

    boolean existsByUser_IdAndCreatedAtAfter(Long userId, java.time.Instant after);
}
