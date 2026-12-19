package com.shiftmanager.admin;

import jakarta.persistence.*;

import java.time.Instant;

/** Segundo factor de un administrador de la plataforma. Sin {@code enrolledAt} todavía no confirmó su app. */
@Entity
@Table(name = "platform_admins")
public class PlatformAdmin {
    @Id
    @Column(name = "user_id")
    private Long userId;

    @Column(name = "totp_secret")
    private String totpSecret;

    @Column(name = "enrolled_at")
    private Instant enrolledAt;

    @Column(name = "last_step", nullable = false)
    private long lastStep;

    @Column(nullable = false)
    private boolean enabled = true;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    protected PlatformAdmin() {}

    public PlatformAdmin(Long userId) { this.userId = userId; }

    public Long getUserId() { return userId; }
    public String getTotpSecret() { return totpSecret; }
    public boolean isEnrolled() { return enrolledAt != null; }
    public boolean isEnabled() { return enabled; }
    public long getLastStep() { return lastStep; }

    /** Clave pendiente de confirmar (solo antes de la primera confirmación). */
    void ensureSecret() {
        if (totpSecret == null) totpSecret = Totp.newSecret();
    }

    /** Código aceptado: confirma el alta y evita que se reutilice el mismo código. */
    void accept(long step) {
        lastStep = step;
        if (enrolledAt == null) enrolledAt = Instant.now();
    }
}
