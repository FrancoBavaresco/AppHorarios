package com.shiftmanager.auth;

import com.shiftmanager.audit.AuditService;
import com.shiftmanager.common.error.NotFoundException;
import com.shiftmanager.common.security.AppProperties;
import com.shiftmanager.common.security.CurrentUser;
import com.shiftmanager.employee.InvitationTokens;
import com.shiftmanager.notification.EmailNotifier.EmailVerificationIssued;
import com.shiftmanager.notification.MailQuota;
import com.shiftmanager.notification.Mailer;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;

/**
 * Confirmar que el correo de la cuenta es de la persona. Hasta entonces puede usar la app, pero no le llegan avisos por
 * correo y, si es el dueño, las invitaciones de su empresa no salen por correo (el enlace se comparte a mano).
 */
@Service
public class EmailVerificationService {
    static final Duration TTL = Duration.ofDays(3);
    static final Duration COOLDOWN = Duration.ofMinutes(5);

    private final UserRepository users;
    private final Mailer mailer;
    private final MailQuota quota;
    private final AuditService audit;
    private final AppProperties props;
    private final ApplicationEventPublisher events;

    public EmailVerificationService(UserRepository users, Mailer mailer, MailQuota quota, AuditService audit,
                                    AppProperties props, ApplicationEventPublisher events) {
        this.users = users;
        this.mailer = mailer;
        this.quota = quota;
        this.audit = audit;
        this.props = props;
        this.events = events;
    }

    /** ¿Hay que pedirle que lo confirme? Sin correo en el servidor no hay cómo (ni hace falta). */
    public boolean needed(User user) { return mailer.enabled() && !user.isEmailVerified(); }

    /** Manda el enlace (uno cada 5 minutos, el último es el que vale). Devuelve si salió. */
    @Transactional
    public boolean send(User user) { return send(user, null); }

    /** Con empresa (alguien que ella sumó) cuenta también para el tope diario de esa empresa: una sola no agota el de todas. */
    @Transactional
    public boolean send(User user, Long companyId) {
        Instant now = Instant.now();
        if (!needed(user) || user.emailTokenSentAfter(now.minus(COOLDOWN))) return false;
        if (!quota.take(MailQuota.Kind.VERIFICATION, companyId, user.getEmail())) return false;
        String token = InvitationTokens.newToken();
        user.issueEmailToken(InvitationTokens.hash(token), now);
        events.publishEvent(new EmailVerificationIssued(user.getEmail(), props.frontendUrl().replaceAll("/+$", "") + "/verify/" + token));
        return true;
    }

    @Transactional
    public boolean resend(CurrentUser cu) {
        return send(users.findById(cu.userId()).orElseThrow(() -> new NotFoundException("Usuario no encontrado")));
    }

    @Transactional
    public void confirm(String token) {
        Instant now = Instant.now();
        User user = (token == null || token.length() > 100 ? java.util.Optional.<User>empty() : users.findByEmailTokenHash(InvitationTokens.hash(token)))
                .filter(u -> u.isActive() && u.emailTokenSentAfter(now.minus(TTL)))
                .orElseThrow(() -> new NotFoundException("El enlace no es válido o ya venció. Pedí uno nuevo desde la app."));
        if (user.isEmailVerified()) return; // tocarlo dos veces no es un error
        user.verifyEmail(now);
        audit.record(null, user.getId(), "EMAIL_VERIFIED", "User", user.getId(), null);
    }
}
