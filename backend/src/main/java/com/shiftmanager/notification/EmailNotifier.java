package com.shiftmanager.notification;

import com.shiftmanager.auth.User;
import com.shiftmanager.auth.UserRepository;
import com.shiftmanager.common.security.AppProperties;
import com.shiftmanager.company.Company;
import com.shiftmanager.company.CompanyRepository;
import com.shiftmanager.employee.MembershipRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Collection;

/**
 * Copia por correo de las notificaciones de la app y envío de invitaciones. Actúa recién cuando la transacción que
 * las originó se confirma, para no mandar avisos de cambios que terminaron revirtiéndose.
 */
@Component
public class EmailNotifier {
    /** Notificaciones internas recién creadas (las publica {@link NotificationService#notify}). */
    public record NotificationsCreated(Long companyId, Collection<Long> userIds, NotificationType type, String title,
                                       String body, String entityType, Long entityId) {}

    /** Invitación emitida a alguien sin cuenta (la publica el módulo de empleados). */
    public record InvitationIssued(String email, String firstName, String companyName, String inviterName, String url,
                                   Instant expiresAt, ZoneId zone) {}

    /** Enlace para restablecer la contraseña (lo pide el soporte de la plataforma). */
    public record PasswordResetIssued(String email, String firstName, String url, long minutes) {}

    /** Enlace para confirmar que el correo es de la persona. */
    public record EmailVerificationIssued(String email, String url) {}

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final Mailer mailer;
    private final UserRepository users;
    private final MembershipRepository memberships;
    private final CompanyRepository companies;
    private final AppProperties app;
    private final MailQuota quota;

    public EmailNotifier(Mailer mailer, UserRepository users, MembershipRepository memberships, CompanyRepository companies,
                         AppProperties app, MailQuota quota) {
        this.quota = quota;
        this.mailer = mailer;
        this.users = users;
        this.memberships = memberships;
        this.companies = companies;
        this.app = app;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void on(NotificationsCreated e) {
        mailer.runAsync(() -> send(e));
    }

    private void send(NotificationsCreated e) {
        String company = companies.findById(e.companyId()).map(Company::getName).orElse("Shift Manager");
        String link = base() + path(e.entityType());
        for (User u : users.findAllById(e.userIds())) {
            // Solo personas con cuenta creada y correo confirmado, que quieren avisos y siguen activas en esa empresa
            if (!u.isActive() || !u.hasAccount() || !u.isEmailVerified() || !u.isEmailNotifications()) continue;
            if (memberships.findActive(u.getId(), e.companyId()).isEmpty()) continue;
            MailQuota.Notice left = quota.takeNotice(u.getEmail());
            if (left == MailQuota.Notice.NONE) continue;
            String body = left == MailQuota.Notice.OK ? e.body() : (e.body() == null ? "" : e.body() + " — ")
                    + "Por hoy no te mandamos más avisos por correo: los demás los ves en la campana de la app.";
            mailer.send(MailTemplates.notification(u.getEmail(), u.getFirstName(), company, e.title(), body, link));
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void on(InvitationIssued e) {
        mailer.sendAsync(MailTemplates.invitation(e.email(), e.firstName(), e.companyName(), e.inviterName(), e.url(),
                e.expiresAt().atZone(e.zone()).format(DATE)));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void on(PasswordResetIssued e) {
        mailer.sendAsync(MailTemplates.passwordReset(e.email(), e.firstName(), e.url(), e.minutes()));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void on(EmailVerificationIssued e) {
        mailer.sendAsync(MailTemplates.verifyEmail(e.email(), e.url()));
    }

    private String base() {
        String b = app.frontendUrl();
        return b.endsWith("/") ? b.substring(0, b.length() - 1) : b;
    }

    /** Pantalla de la app donde se ve el tema de la notificación. */
    static String path(String entityType) {
        if (entityType == null) return "/";
        return switch (entityType) {
            case "Schedule", "Shift" -> "/my-schedule";
            case "ShiftSwap" -> "/swaps";
            case "Overtime" -> "/hours";
            case "Membership" -> "/employees";
            default -> "/";
        };
    }
}
