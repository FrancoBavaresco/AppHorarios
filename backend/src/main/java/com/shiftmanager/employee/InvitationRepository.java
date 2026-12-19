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

    /** Personas activas sin cuenta cuya última invitación venció sin aceptarse (y no tienen otra abierta). */
    @Query("""
            select distinct m from Invitation i join i.membership m join m.user u
            where i.companyId = :companyId and i.acceptedAt is null and i.revokedAt is null and i.expiresAt <= :now
              and m.active = true and u.active = true and u.passwordHash is null and u.googleSubject is null
              and not exists (select j from Invitation j where j.membership = m and j.acceptedAt is null
                              and j.revokedAt is null and j.expiresAt > :now)
            """)
    List<Membership> findExpiredPending(Long companyId, Instant now);

    @Query("""
            select i from Invitation i
            where i.companyId = :companyId and i.acceptedAt is null and i.revokedAt is null and i.expiresAt > :now
            """)
    List<Invitation> findPendingByCompany(Long companyId, Instant now);
}
