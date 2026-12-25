package com.shiftmanager.auth;

import com.shiftmanager.audit.AuditService;
import com.shiftmanager.common.error.NotFoundException;
import com.shiftmanager.common.security.AppProperties;
import com.shiftmanager.common.security.LoginThrottle;
import com.shiftmanager.employee.InvitationTokens;
import com.shiftmanager.notification.EmailNotifier.PasswordResetIssued;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;

/**
 * Restablecer la contraseña con un enlace de un solo uso que llega por correo. Lo emite el soporte de la plataforma:
 * el enlace nunca se muestra a quien lo pide, solo viaja al correo de la persona.
 */
@Service
public class PasswordResetService {
    static final Duration TTL = Duration.ofMinutes(60);
    private static final String INVALID = "El enlace no es válido o ya venció. Pedí uno nuevo.";

    public record ResetInfo(String email, String firstName) {}

    private final PasswordResetRepository resets;
    private final PasswordEncoder encoder;
    private final LoginThrottle throttle;
    private final AuditService audit;
    private final AppProperties props;
    private final ApplicationEventPublisher events;

    public PasswordResetService(PasswordResetRepository resets, PasswordEncoder encoder, LoginThrottle throttle,
                                AuditService audit, AppProperties props, ApplicationEventPublisher events) {
        this.resets = resets;
        this.encoder = encoder;
        this.throttle = throttle;
        this.audit = audit;
        this.props = props;
        this.events = events;
    }

    /** Anula los enlaces abiertos de esa persona, crea uno nuevo y lo manda por correo al terminar la transacción. */
    @Transactional
    public void issue(User user, Long createdBy) {
        Instant now = Instant.now();
        resets.findOpenByUser(user.getId()).forEach(r -> r.revoke(now));
        String token = InvitationTokens.newToken();
        resets.save(new PasswordReset(user, InvitationTokens.hash(token), now.plus(TTL), createdBy));
        String url = props.frontendUrl().replaceAll("/+$", "") + "/reset/" + token;
        events.publishEvent(new PasswordResetIssued(user.getEmail(), user.getFirstName(), url, TTL.toMinutes()));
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
