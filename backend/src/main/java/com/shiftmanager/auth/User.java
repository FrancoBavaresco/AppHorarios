package com.shiftmanager.auth;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import com.shiftmanager.common.AuditedEntity;
import jakarta.persistence.*;

@Entity
@Table(name = "users")
public class User extends AuditedEntity {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String email;

    /** NULL mientras el usuario no aceptó su invitación. */
    @Column(name = "password_hash")
    private String passwordHash;

    @Column(name = "first_name", nullable = false)
    private String firstName;

    @Column(name = "last_name", nullable = false)
    private String lastName;

    @Column(nullable = false)
    private boolean active = true;

    /** Recibir por correo las notificaciones de la app (si el servidor tiene el correo configurado). */
    @Column(name = "email_notifications", nullable = false)
    private boolean emailNotifications = true;

    /** Cuenta de Google vinculada (claim "sub"); permite entrar con Google además de la contraseña (cuentas viejas pueden no tenerla: se pide al entrar). */
    @Column(name = "google_subject")
    private String googleSubject;

    /** Las sesiones emitidas antes de este momento ya no valen (NULL = todas valen). */
    @Column(name = "sessions_valid_from")
    private Instant sessionsValidFrom;

    /** NULL = nadie probó que el correo sea de esta persona (ver EmailVerificationService). */
    @Column(name = "email_verified_at")
    private Instant emailVerifiedAt;

    @Column(name = "email_token_hash")
    private String emailTokenHash;

    @Column(name = "email_token_sent_at")
    private Instant emailTokenSentAt;

    protected User() {}

    public User(String email, String passwordHash, String firstName, String lastName) {
        this.email = email.trim().toLowerCase();
        this.passwordHash = passwordHash;
        this.firstName = firstName.trim();
        this.lastName = lastName.trim();
    }

    public Long getId() { return id; }
    public String getEmail() { return email; }
    public String getPasswordHash() { return passwordHash; }
    public String getFirstName() { return firstName; }
    public String getLastName() { return lastName; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
    public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; }
    /** Cierra las sesiones abiertas. A segundos, como la fecha de emisión del token. */
    public void revokeSessions(Instant now) { this.sessionsValidFrom = now.truncatedTo(ChronoUnit.SECONDS); }
    public boolean acceptsSessionFrom(Instant issuedAt) {
        return sessionsValidFrom == null || (issuedAt != null && !issuedAt.isBefore(sessionsValidFrom));
    }
    public boolean hasPassword() { return passwordHash != null; }
    /** Tiene cómo entrar (contraseña o Google): ya no es solo un invitado. */
    public boolean hasAccount() { return passwordHash != null || googleSubject != null; }
    public String getGoogleSubject() { return googleSubject; }
    public void linkGoogle(String subject) { this.googleSubject = subject; }
    public boolean isEmailVerified() { return emailVerifiedAt != null; }
    public void verifyEmail(Instant now) { if (emailVerifiedAt == null) this.emailVerifiedAt = now; }
    public boolean emailTokenSentAfter(Instant t) { return emailTokenSentAt != null && emailTokenSentAt.isAfter(t); }
    public void issueEmailToken(String hash, Instant now) {
        this.emailTokenHash = hash;
        this.emailTokenSentAt = now;
    }
    /** Corrige un correo mal escrito que nadie confirmó: el enlace mandado al anterior deja de valer. */
    public void correctEmail(String email) {
        if (isEmailVerified()) throw new IllegalStateException("El correo ya está confirmado");
        this.email = email.trim().toLowerCase();
        this.emailTokenHash = null;
        this.emailTokenSentAt = null;
    }
    public boolean isEmailNotifications() { return emailNotifications; }
    public void setEmailNotifications(boolean emailNotifications) { this.emailNotifications = emailNotifications; }
    public void setName(String firstName, String lastName) {
        this.firstName = firstName.trim();
        this.lastName = lastName.trim();
    }
}
