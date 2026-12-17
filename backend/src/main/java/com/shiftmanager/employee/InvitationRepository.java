package com.shiftmanager.employee;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface InvitationRepository extends JpaRepository<Invitation, Long> {

    @Query("""
            select i from Invitation i join fetch i.membership m join fetch m.user join fetch m.company
            where i.tokenHash = :tokenHash
            """)
    Optional<Invitation> findByTokenHash(String tokenHash);

    @Query("select i from Invitation i where i.membership.id = :membershipId and i.acceptedAt is null and i.revokedAt is null")
    List<Invitation> findOpenByMembership(Long membershipId);

    @Query("""
            select i from Invitation i
            where i.companyId = :companyId and i.acceptedAt is null and i.revokedAt is null and i.expiresAt > :now
            """)
    List<Invitation> findPendingByCompany(Long companyId, Instant now);
}
