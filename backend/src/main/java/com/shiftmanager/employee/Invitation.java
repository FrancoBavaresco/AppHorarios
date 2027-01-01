package com.shiftmanager.employee;

import jakarta.persistence.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;

@Entity
@Table(name = "invitations")
public class Invitation {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "membership_id")
    private Membership membership;

    @Column(name = "token_hash", nullable = false, unique = true)
    private String tokenHash;

    /** Del enlace que va por correo (NULL = no se mandó): aceptar con ese prueba que el correo es de la persona. */
    @Column(name = "mail_token_hash", unique = true)
    private String mailTokenHash;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "accepted_at")
    private Instant acceptedAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    @Column(name = "created_by", nullable = false)
    private Long createdBy;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected Invitation() {}

    public Invitation(Membership membership, String tokenHash, Instant expiresAt, Long createdBy) {
        this.membership = membership;
        this.companyId = membership.getCompany().getId();
        this.tokenHash = tokenHash;
        this.expiresAt = expiresAt;
        this.createdBy = createdBy;
    }

    public void setMailTokenHash(String hash) { this.mailTokenHash = hash; }
    public boolean isMailToken(String hash) { return hash.equals(mailTokenHash); }

    public boolean isUsable(Instant now) {
        return acceptedAt == null && revokedAt == null && now.isBefore(expiresAt);
    }

    public void accept(Instant now) { this.acceptedAt = now; }
    public void revoke(Instant now) { if (acceptedAt == null && revokedAt == null) this.revokedAt = now; }

    public Long getId() { return id; }
    public Long getCompanyId() { return companyId; }
    public Membership getMembership() { return membership; }
    public Instant getExpiresAt() { return expiresAt; }
    public Instant getAcceptedAt() { return acceptedAt; }
}
