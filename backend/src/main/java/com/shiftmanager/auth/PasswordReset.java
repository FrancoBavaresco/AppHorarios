package com.shiftmanager.auth;

import jakarta.persistence.*;

import java.time.Instant;

/** Enlace de un solo uso para elegir una contraseña nueva. */
@Entity
@Table(name = "password_resets")
public class PasswordReset {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id")
    private User user;

    @Column(name = "token_hash", nullable = false, unique = true)
    private String tokenHash;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "used_at")
    private Instant usedAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    @Column(name = "created_by")
    private Long createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    protected PasswordReset() {}

    public PasswordReset(User user, String tokenHash, Instant expiresAt, Long createdBy) {
        this.user = user;
        this.tokenHash = tokenHash;
        this.expiresAt = expiresAt;
        this.createdBy = createdBy;
    }

    public User getUser() { return user; }
    public boolean isUsable(Instant now) { return usedAt == null && revokedAt == null && expiresAt.isAfter(now); }
    public void use(Instant now) { this.usedAt = now; }
    public void revoke(Instant now) { this.revokedAt = now; }
}
