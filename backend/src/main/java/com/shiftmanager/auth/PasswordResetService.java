package com.shiftmanager.auth;

import com.shiftmanager.audit.AuditService;
import com.shiftmanager.common.error.ConflictException;
import com.shiftmanager.common.error.NotFoundException;
import com.shiftmanager.common.security.AppProperties;
import com.shiftmanager.common.security.LoginThrottle;
import com.shiftmanager.employee.InvitationTokens;
import com.shiftmanager.notification.EmailNotifier.PasswordResetIssued;
import com.shiftmanager.notification.MailQuota;
import com.shiftmanager.notification.Mailer;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;

/**
 * Restablecer la contraseña con un enlace de un solo uso que llega por correo. Lo pide la persona («Olvidé mi
 * contraseña») o lo emite el soporte de la plataforma: el enlace nunca se muestra, solo viaja a su correo.
 */
@Service
public class PasswordResetService {
    static final Duration TTL = Duration.ofMinutes(60);
    /** Pausa entre dos pedidos de la misma persona, para que no se use para llenarle el correo. */
    static final Duration COOLDOWN = Duration.ofMinutes(5);
    private static final String INVALID = "El enlace no es válido o ya venció. Pedí uno nuevo.";

    public record ResetInfo(String email, String firstName) {}

    private final PasswordResetRepository resets;
    private final PasswordEncoder encoder;
    private final LoginThrottle throttle;
    private final AuditService audit;
    private final AppProperties props;
    private final ApplicationEventPublisher events;
    private final UserRepository users;
    private final Mailer mailer;
    private final MailQuota quota;

    public PasswordResetService(PasswordResetRepository resets, PasswordEncoder encoder, LoginThrottle throttle,
                                AuditService audit, AppProperties props, ApplicationEventPublisher events,
                                UserRepository users, Mailer mailer, MailQuota quota) {
        this.quota = quota;
        this.users = users;
        this.mailer = mailer;
        this.resets = resets;
        this.encoder = encoder;
        this.throttle = throttle;
        this.audit = audit;
        this.props = props;
        this.events = events;
    }

    public boolean available() { return mailer.enabled(); }

    /**
     * La persona pide su enlace. No dice si la cuenta existe. A quien solo fue invitado no se le manda: su enlace es
     * el de la invitación.
     */
    @Transactional
    public void request(String email) {
        if (!available()) throw new ConflictException("El servidor no puede enviar correos. Pedile ayuda a tu encargado.");
        users.findByEmail(email.trim().toLowerCase(java.util.Locale.ROOT))
                .filter(u -> u.isActive() && u.hasAccount())
                .filter(u -> !resets.existsByUser_IdAndCreatedAtAfter(u.getId(), Instant.now().minus(COOLDOWN)))
                .filter(u -> quota.take(MailQuota.Kind.PASSWORD_RESET, null, u.getEmail()))
                .ifPresent(u -> {
                    issue(u, u.getId());
                    audit.record(null, u.getId(), "PASSWORD_RESET_REQUESTED", "User", u.getId(), null);
                });
    }

    /** Anula los enlaces abiertos de esa persona, crea uno nuevo y lo manda por correo al terminar la transacción. */
    @Transactional
    public void issue(User user, Long createdBy) {
        Instant now = Instant.now();
        resets.findOpenByUser(user.getId()).forEach(r -> r.revoke(now));
        String token = InvitationTokens.newToken();
        resets.save(new PasswordReset(user, InvitationTokens.hash(token), now.plus(TTL), createdBy));
        String url = props.frontendUrl().replaceAll("/+$", "") + "/reset/" + token;
        events.publishEvent(new PasswordResetIssued(user.getEmail(), user.isEmailVerified() ? user.getFirstName() : null, url, TTL.toMinutes()));
    }

    @Transactional(readOnly = true)
    public ResetInfo info(String token) {
        User u = usable(token).getUser();
        return new ResetInfo(u.getEmail(), u.getFirstName());
    }

    @Transactional
    public void reset(String token, String password) {
        PasswordReset r = usable(token);
        User u = r.getUser();
        u.setPasswordHash(encoder.encode(password));
        r.use(Instant.now());
        u.verifyEmail(Instant.now()); // el enlace solo viaja a su casilla
        u.revokeSessions(Instant.now()); // quien conocía la contraseña anterior queda afuera
        throttle.unlock(u.getEmail());
        audit.record(null, u.getId(), "PASSWORD_RESET", "User", u.getId(), null);
    }

    private PasswordReset usable(String token) {
        if (token == null || token.length() > 100) throw new NotFoundException(INVALID);
        PasswordReset r = resets.findByTokenHash(InvitationTokens.hash(token)).orElseThrow(() -> new NotFoundException(INVALID));
        if (!r.isUsable(Instant.now()) || !r.getUser().isActive()) throw new NotFoundException(INVALID);
        return r;
    }
}
