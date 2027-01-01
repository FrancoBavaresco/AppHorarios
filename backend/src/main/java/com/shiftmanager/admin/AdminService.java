package com.shiftmanager.admin;

import com.shiftmanager.audit.AuditService;
import com.shiftmanager.common.error.NotFoundException;
import com.shiftmanager.common.security.LoginThrottle;
import com.shiftmanager.notification.Mailer;
import com.shiftmanager.scheduling.ScheduleIssuesService;
import com.shiftmanager.scheduling.ScheduleRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Nivel 1 del panel de soporte: cifras y estados de cada empresa, SIN datos personales (ni nombres ni correos del
 * personal, ni horarios, ni observaciones). Solo lectura. Cada consulta del detalle queda auditada.
 */
@Service
public class AdminService {

    public record Overview(long companies, long activeCompanies, long users, long activeMemberships, boolean mailEnabled,
                           Instant lastBackupAt, Instant lastBackupErrorAt) {}

    public record CompanyRow(Long id, String name, Instant createdAt, String timeZone, boolean active, boolean joinEnabled,
                             long branches, long employees, long managers, Instant lastActivity) {}

    public record People(long owners, long managers, long employees, long invited, long inactive) {}

    public record MonthStatus(int year, int month, String status, Integer version, Instant publishedAt) {}

    /** alerts: cantidad de alertas de planificación del mes actual por tipo (código), sin nombres ni mensajes. */
    public record BranchStatus(Long id, String name, boolean active, long staff, MonthStatus current, MonthStatus next,
                               Map<String, Long> alerts) {}

    public record Activity(String action, String entityType, Instant at) {}

    /** level: ERROR (impide trabajar), WARNING (conviene revisarlo), INFO. */
    public record Finding(String level, String message) {}

    public record CompanyDetail(CompanyRow company, People people, List<BranchStatus> branches, long openInvitations,
                                long expiredInvitations, long pendingJoinRequests, long lockedAccounts,
                                long emailNotificationsOff, boolean mailEnabled, List<Activity> recentActivity,
                                List<Finding> findings) {}

    private static final String COMPANY_ROW = """
            select c.id, c.name, c.created_at, c.time_zone, c.active, c.join_enabled,
              (select count(*) from branches b where b.company_id = c.id and b.active) as branches,
              (select count(*) from memberships m where m.company_id = c.id and m.active and m.role = 'EMPLOYEE') as employees,
              (select count(*) from memberships m where m.company_id = c.id and m.active and m.role in ('OWNER', 'MANAGER')) as managers,
              (select max(a.created_at) from audit_logs a where a.company_id = c.id) as last_activity
            from companies c
            """;

    private final JdbcTemplate db;
    private final Mailer mailer;
    private final LoginThrottle throttle;
    private final AuditService audit;
    private final ScheduleRepository schedules;
    private final ScheduleIssuesService issues;

    public AdminService(JdbcTemplate db, Mailer mailer, LoginThrottle throttle, AuditService audit,
                        ScheduleRepository schedules, ScheduleIssuesService issues) {
        this.schedules = schedules;
        this.issues = issues;
        this.db = db;
        this.mailer = mailer;
        this.throttle = throttle;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public Overview overview() {
        return db.queryForObject("""
                select (select count(*) from companies),
                       (select count(*) from companies where active),
                       (select count(*) from users where active),
                       (select count(*) from memberships where active),
                       (select last_ok_at from backup_status),
                       (select last_error_at from backup_status)
                """, (rs, i) -> new Overview(rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4), mailer.enabled(),
                        instant(rs, 5), instant(rs, 6)));
    }

    @Transactional(readOnly = true)
    public List<CompanyRow> companies() {
        return db.query(COMPANY_ROW + " order by lower(c.name)", AdminService::companyRow);
    }

    @Transactional
    public CompanyDetail company(Long adminUserId, Long id) {
        CompanyRow c = db.query(COMPANY_ROW + " where c.id = ?", AdminService::companyRow, id).stream().findFirst()
                .orElseThrow(() -> new NotFoundException("Empresa no encontrada"));
        People people = db.queryForObject("""
                select count(*) filter (where m.active and m.role = 'OWNER'),
                       count(*) filter (where m.active and m.role = 'MANAGER'),
                       count(*) filter (where m.active and m.role = 'EMPLOYEE' and m.accepted_at is not null),
                       count(*) filter (where m.active and m.accepted_at is null),
                       count(*) filter (where not m.active)
                from memberships m where m.company_id = ?
                """, (rs, i) -> new People(rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4), rs.getLong(5)), id);

        LocalDate today = LocalDate.now(zone(c.timeZone()));
        YearMonth now = YearMonth.from(today), next = now.plusMonths(1);
        List<BranchStatus> branches = db.query("""
                select b.id, b.name, b.active,
                  (select count(*) from branch_assignments a join memberships m on m.id = a.membership_id
                    where a.branch_id = b.id and a.end_date is null and m.active and m.role = 'EMPLOYEE') as staff
                from branches b where b.company_id = ? order by b.active desc, lower(b.name)
                """, (rs, i) -> new BranchStatus(rs.getLong(1), rs.getString(2), rs.getBoolean(3), rs.getLong(4),
                        month(rs.getLong(1), now), month(rs.getLong(1), next), alertCounts(id, rs.getLong(1), now)), id);

        long openInv = count("""
                select count(*) from invitations where company_id = ? and accepted_at is null and revoked_at is null and expires_at > now()
                """, id);
        long expiredInv = count("""
                select count(*) from invitations i join memberships m on m.id = i.membership_id
                where i.company_id = ? and i.accepted_at is null and i.revoked_at is null and i.expires_at <= now()
                  and m.active and m.accepted_at is null
                  and not exists (select 1 from invitations j where j.membership_id = i.membership_id
                                  and j.accepted_at is null and j.revoked_at is null and j.expires_at > now())
                """, id);
        long pendingJoin = count("select count(*) from join_requests where company_id = ? and status = 'PENDING'", id);
        long mailOff = count("""
                select count(*) from memberships m join users u on u.id = m.user_id
                where m.company_id = ? and m.active and not u.email_notifications
                """, id);
        // Los correos se usan solo acá adentro para consultar el freno de ingresos: no salen en la respuesta
        long locked = db.queryForList("""
                select u.email from memberships m join users u on u.id = m.user_id where m.company_id = ? and m.active
                """, String.class, id).stream().filter(throttle::isLocked).count();
        List<Activity> activity = db.query("""
                select action, entity_type, created_at from audit_logs where company_id = ? order by created_at desc limit 15
                """, (rs, i) -> new Activity(rs.getString(1), rs.getString(2), instant(rs, 3)), id);

        List<Finding> findings = findings(c, people, branches, expiredInv, pendingJoin, locked, today);
        audit.record(null, adminUserId, "ADMIN_VIEW_COMPANY", "Company", id, Map.of("company", c.name()));
        return new CompanyDetail(c, people, branches, openInv, expiredInv, pendingJoin, locked, mailOff, mailer.enabled(),
                activity, findings);
    }

    /** Solo cuenta por código: los mensajes llevan nombres de personas y no salen del nivel 1. */
    private Map<String, Long> alertCounts(Long companyId, Long branchId, YearMonth period) {
        Map<String, Long> out = new TreeMap<>();
        schedules.findByBranchAndPeriod(branchId, (short) period.getYear(), (short) period.getMonthValue())
                .ifPresent(s -> issues.issues(s, companyId).forEach(i -> out.merge(i.code(), 1L, Long::sum)));
        return out;
    }

    private List<Finding> findings(CompanyRow c, People p, List<BranchStatus> branches, long expiredInv, long pendingJoin,
                                   long locked, LocalDate today) {
        List<Finding> out = new ArrayList<>();
        if (!c.active()) out.add(new Finding("ERROR", "La empresa está desactivada."));
        if (p.owners() == 0) out.add(new Finding("ERROR", "No tiene un dueño activo: nadie puede administrar encargados."));
        if (p.owners() + p.managers() == 0) out.add(new Finding("ERROR", "No tiene dueño ni encargados activos: nadie puede administrarla."));
        if (!mailer.enabled()) out.add(new Finding("WARNING", "El correo está desactivado en el servidor: no salen invitaciones ni avisos por mail."));
        if (locked > 0) out.add(new Finding("WARNING", locked + (locked == 1 ? " cuenta bloqueada" : " cuentas bloqueadas") + " temporalmente por intentos fallidos de ingreso."));
        if (expiredInv > 0) out.add(new Finding("WARNING", expiredInv + (expiredInv == 1 ? " invitación vencida" : " invitaciones vencidas") + " sin aceptar: hay que generar una nueva desde la ficha del empleado."));
        if (pendingJoin > 0) out.add(new Finding("INFO", pendingJoin + (pendingJoin == 1 ? " pedido" : " pedidos") + " para sumarse esperando aprobación."));
        if (p.invited() > 0) out.add(new Finding("INFO", p.invited() + (p.invited() == 1 ? " persona" : " personas") + " todavía no activó su cuenta."));
        for (BranchStatus b : branches) {
            if (!b.active()) continue;
            if (b.staff() == 0) out.add(new Finding("INFO", "La sucursal «" + b.name() + "» no tiene personal asignado."));
            if (b.staff() > 0 && !"PUBLISHED".equals(b.current().status())) {
                out.add(new Finding("WARNING", "La sucursal «" + b.name() + "» no tiene publicado el horario de este mes: sus empleados no ven turnos."));
            }
            if (b.staff() > 0 && today.getDayOfMonth() >= 20 && !"PUBLISHED".equals(b.next().status())) {
                out.add(new Finding("INFO", "La sucursal «" + b.name() + "» todavía no publicó el horario del mes que viene."));
            }
        }
        if (out.isEmpty()) out.add(new Finding("INFO", "No se detectaron problemas."));
        return out;
    }

    private MonthStatus month(Long branchId, YearMonth ym) {
        return db.query("""
                select status, current_version, published_at from schedules where branch_id = ? and year = ? and month = ?
                """, (rs, i) -> new MonthStatus(ym.getYear(), ym.getMonthValue(), rs.getString(1),
                        (Integer) rs.getObject(2), instant(rs, 3)), branchId, ym.getYear(), ym.getMonthValue())
                .stream().findFirst().orElse(new MonthStatus(ym.getYear(), ym.getMonthValue(), "NONE", null, null));
    }

    private long count(String sql, Object... args) {
        Long n = db.queryForObject(sql, Long.class, args);
        return n == null ? 0 : n;
    }

    private static CompanyRow companyRow(ResultSet rs, int i) throws SQLException {
        return new CompanyRow(rs.getLong("id"), rs.getString("name"), instant(rs, "created_at"), rs.getString("time_zone"),
                rs.getBoolean("active"), rs.getBoolean("join_enabled"), rs.getLong("branches"), rs.getLong("employees"),
                rs.getLong("managers"), instant(rs, "last_activity"));
    }

    private static Instant instant(ResultSet rs, String col) throws SQLException {
        Timestamp t = rs.getTimestamp(col);
        return t == null ? null : t.toInstant();
    }

    private static Instant instant(ResultSet rs, int col) throws SQLException {
        Timestamp t = rs.getTimestamp(col);
        return t == null ? null : t.toInstant();
    }

    private static ZoneId zone(String id) {
        try { return ZoneId.of(id); } catch (Exception e) { return ZoneId.of("UTC"); }
    }
}
