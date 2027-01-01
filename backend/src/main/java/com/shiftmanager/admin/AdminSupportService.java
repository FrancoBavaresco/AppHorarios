package com.shiftmanager.admin;

import com.shiftmanager.audit.AuditService;
import com.shiftmanager.auth.PasswordResetService;
import com.shiftmanager.auth.User;
import com.shiftmanager.auth.UserRepository;
import com.shiftmanager.common.error.ConflictException;
import com.shiftmanager.common.error.NotFoundException;
import com.shiftmanager.common.security.LoginThrottle;
import com.shiftmanager.employee.EmployeeService;
import com.shiftmanager.employee.MembershipRepository;
import com.shiftmanager.notification.Mailer;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;
import java.util.Map;

/**
 * Acciones de soporte seguras: nunca muestran ni escriben contraseñas o enlaces. Lo que se manda va al correo de la
 * persona; cada acción queda auditada sin empresa (no aparece en los historiales de la empresa).
 */
@Service
public class AdminSupportService {
    public record ActionResult(int count, String message) {}

    private final JdbcTemplate db;
    private final LoginThrottle throttle;
    private final EmployeeService employees;
    private final PasswordResetService resets;
    private final UserRepository users;
    private final MembershipRepository memberships;
    private final Mailer mailer;
    private final AuditService audit;

    public AdminSupportService(JdbcTemplate db, LoginThrottle throttle, EmployeeService employees, PasswordResetService resets,
                               UserRepository users, MembershipRepository memberships, Mailer mailer, AuditService audit) {
        this.db = db;
        this.throttle = throttle;
        this.employees = employees;
        this.resets = resets;
        this.users = users;
        this.memberships = memberships;
        this.mailer = mailer;
        this.audit = audit;
    }

    /** Borra el freno de ingresos de las cuentas de la empresa (los correos no salen de acá). */
    @Transactional
    public ActionResult unlock(Long adminUserId, Long companyId) {
        String name = companyName(companyId);
        int count = (int) db.queryForList("""
                select u.email from memberships m join users u on u.id = m.user_id where m.company_id = ? and m.active
                """, String.class, companyId).stream().filter(throttle::unlock).count();
        audit.record(null, adminUserId, "ADMIN_UNLOCK_LOGINS", "Company", companyId, Map.of("company", name, "count", count));
        return new ActionResult(count, count == 0 ? "No había cuentas bloqueadas."
                : count == 1 ? "Se desbloqueó 1 cuenta." : "Se desbloquearon " + count + " cuentas.");
    }

    @Transactional
    public ActionResult resendInvitations(Long adminUserId, Long companyId) {
        String name = companyName(companyId);
        requireMail();
        int count = employees.resendExpiredInvitations(companyId, adminUserId);
        audit.record(null, adminUserId, "ADMIN_INVITATIONS_RESENT", "Company", companyId, Map.of("company", name, "count", count));
        return new ActionResult(count, count == 0 ? "No se reenvió ninguna: no hay vencidas, el dueño todavía no confirmó su correo o se llegó al tope de hoy."
                : count == 1 ? "Se reenvió 1 invitación por correo." : "Se reenviaron " + count + " invitaciones por correo.");
    }

    /** Manda un enlace para elegir contraseña nueva a una persona activa de la empresa (el correo lo da quien pide ayuda). */
    @Transactional
    public ActionResult passwordReset(Long adminUserId, Long companyId, String email) {
        String name = companyName(companyId);
        requireMail();
        String normalized = email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
        User user = users.findByEmail(normalized)
                .filter(u -> u.isActive() && memberships.existsByUserIdAndCompanyIdAndActiveTrueAndCompanyActiveTrue(u.getId(), companyId))
                .orElseThrow(() -> new NotFoundException("Ese correo no corresponde a una persona activa de esta empresa."));
        resets.issue(user, adminUserId);
        audit.record(null, adminUserId, "ADMIN_PASSWORD_RESET_SENT", "User", user.getId(), Map.of("company", name));
        return new ActionResult(1, "Le enviamos a ese correo un enlace para elegir una contraseña nueva (vence en 1 hora).");
    }

    private String companyName(Long companyId) {
        return db.queryForList("select name from companies where id = ?", String.class, companyId).stream().findFirst()
                .orElseThrow(() -> new NotFoundException("Empresa no encontrada"));
    }

    private void requireMail() {
        if (!mailer.enabled()) throw new ConflictException("El correo del servidor está desactivado: no se puede enviar nada.");
    }
}
