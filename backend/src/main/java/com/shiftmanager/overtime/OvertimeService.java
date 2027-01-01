package com.shiftmanager.overtime;

import com.shiftmanager.audit.AuditService;
import com.shiftmanager.auth.User;
import com.shiftmanager.auth.UserRepository;
import com.shiftmanager.branch.Branch;
import com.shiftmanager.branch.BranchService;
import com.shiftmanager.common.error.ConflictException;
import com.shiftmanager.common.error.ForbiddenException;
import com.shiftmanager.common.error.InvalidRequestException;
import com.shiftmanager.common.error.NotFoundException;
import com.shiftmanager.common.security.CurrentUser;
import com.shiftmanager.common.time.LocalRange;
import com.shiftmanager.employee.Membership;
import com.shiftmanager.employee.MembershipRepository;
import com.shiftmanager.notification.NotificationService;
import com.shiftmanager.notification.NotificationType;
import com.shiftmanager.overtime.OvertimeDtos.*;
import com.shiftmanager.overtime.OvertimeEntry.Source;
import com.shiftmanager.overtime.OvertimeEntry.Status;
import com.shiftmanager.scheduling.SchedulingSupport;
import com.shiftmanager.scheduling.ShiftRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.util.*;
import java.util.stream.Collectors;

/**
 * RF-07: el empleado pide el registro de horas extras (fecha, horario, motivo) y el encargado lo aprueba o rechaza;
 * el encargado también puede cargarlas directamente (quedan aprobadas). Solo las aprobadas cuentan en estadísticas.
 * Una hora extra no puede superponerse con un turno de la persona ni con otra hora extra vigente.
 */
@Service
public class OvertimeService {
    static final String ENTITY = "Overtime";
    /** Ventana para pedir horas: hasta 3 meses atrás y 1 mes adelante (pedido anticipado). */
    static final int MAX_DAYS_BACK = 92, MAX_DAYS_AHEAD = 31;

    private final OvertimeRepository repo;
    private final MembershipRepository memberships;
    private final ShiftRepository shifts;
    private final UserRepository users;
    private final BranchService branches;
    private final SchedulingSupport support;
    private final AuditService audit;
    private final NotificationService notifications;
    private final com.shiftmanager.vacation.VacationRequestRepository vacations;
    private final com.shiftmanager.absence.AbsenceRepository absences;

    public OvertimeService(OvertimeRepository repo, MembershipRepository memberships, ShiftRepository shifts,
                           UserRepository users, BranchService branches, SchedulingSupport support,
                           AuditService audit, NotificationService notifications,
                           com.shiftmanager.vacation.VacationRequestRepository vacations,
                           com.shiftmanager.absence.AbsenceRepository absences) {
        this.vacations = vacations;
        this.absences = absences;
        this.repo = repo;
        this.memberships = memberships;
        this.shifts = shifts;
        this.users = users;
        this.branches = branches;
        this.support = support;
        this.audit = audit;
        this.notifications = notifications;
    }

    // ------------------------------------------------------------------ consultas

    @Transactional(readOnly = true)
    public List<OvertimeResponse> mine(CurrentUser cu) {
        return toResponses(cu, repo.findForMember(cu.membershipId()));
    }

    @Transactional(readOnly = true)
    public List<OvertimeResponse> search(CurrentUser cu, Status status, Long membershipId, Long branchId,
                                         LocalDate from, LocalDate to) {
        return toResponses(cu, repo.search(cu.companyId(), status, membershipId, branchId, from, to));
    }

    // ------------------------------------------------------------------ casos de uso

    /** Pedido del propio empleado (también un encargado puede pedir las suyas). */
    @Transactional
    public OvertimeResponse request(CurrentUser cu, OvertimeRequest req) {
        Membership m = member(cu, cu.membershipId());
        OvertimeEntry o = build(cu, m, req, Source.EMPLOYEE_REQUEST);
        repo.save(o);
        audit.record(cu.companyId(), cu.userId(), "OVERTIME_REQUESTED", ENTITY, o.getId(), details(o));
        List<Long> managers = memberships.findActiveManagers(cu.companyId()).stream()
                .map(x -> x.getUser().getId()).filter(id -> !id.equals(cu.userId())).toList();
        notifications.notify(cu.companyId(), managers, NotificationType.OVERTIME_REQUESTED,
                name(m) + " pidió registrar horas extras", summary(o), ENTITY, o.getId());
        return toResponse(cu, o, names(o));
    }

    /** Carga directa del encargado: queda aprobada. */
    @Transactional
    public OvertimeResponse record(CurrentUser cu, OvertimeRequest req) {
        if (req.membershipId() == null) throw new InvalidRequestException("Indicá el empleado.");
        checkNotOwn(cu, req.membershipId());
        Membership m = member(cu, req.membershipId());
        if (!m.isActive()) throw new ConflictException("El empleado está dado de baja.");
        OvertimeEntry o = build(cu, m, req, Source.MANAGER_ENTRY);
        o.review(Status.APPROVED, cu.userId(), null, Instant.now());
        repo.save(o);
        audit.record(cu.companyId(), cu.userId(), "OVERTIME_RECORDED", ENTITY, o.getId(), details(o));
        if (!m.getUser().getId().equals(cu.userId())) {
            notifications.notify(cu.companyId(), List.of(m.getUser().getId()), NotificationType.OVERTIME_RECORDED,
                    "Se registraron horas extras a tu nombre", summary(o), ENTITY, o.getId());
        }
        return toResponse(cu, o, names(o));
    }

    @Transactional
    public OvertimeResponse review(CurrentUser cu, Long id, boolean approve, String comment) {
        OvertimeEntry o = find(cu, id);
        checkNotOwn(cu, o.getMembership().getId());
        if (o.getStatus() != Status.PENDING) throw new ConflictException("La solicitud ya fue resuelta.");
        if (approve) ensureFree(o.getMembership(), o.getWorkDate(), o.getStartsAt(), o.getEndsAt(), o.getId());
        o.review(approve ? Status.APPROVED : Status.REJECTED, cu.userId(), blankToNull(comment), Instant.now());
        Map<String, Object> d = details(o);
        if (o.getReviewComment() != null) d.put("comment", o.getReviewComment());
        audit.record(cu.companyId(), cu.userId(), approve ? "OVERTIME_APPROVED" : "OVERTIME_REJECTED", ENTITY, o.getId(), d);
        notifications.notify(cu.companyId(), List.of(o.getMembership().getUser().getId()),
                approve ? NotificationType.OVERTIME_APPROVED : NotificationType.OVERTIME_REJECTED,
                approve ? "Se aprobaron tus horas extras" : "Se rechazaron tus horas extras",
                summary(o) + (o.getReviewComment() == null ? "" : " — " + o.getReviewComment()), ENTITY, o.getId());
        return toResponse(cu, o, names(o));
    }

    /** El empleado cancela su pedido pendiente; el encargado puede anular uno pendiente o aprobado. */
    @Transactional
    public OvertimeResponse cancel(CurrentUser cu, Long id) {
        OvertimeEntry o = find(cu, id);
        boolean owner = o.getMembership().getId().equals(cu.membershipId());
        if (!owner && !cu.isManager()) throw new AccessDeniedException("Solo quien la pidió puede cancelarla.");
        if (!canCancel(cu, o)) {
            throw new ConflictException(o.getStatus() == Status.PENDING || o.getStatus() == Status.APPROVED
                    ? "Solo el encargado puede anular horas ya aprobadas." : "La solicitud ya está cerrada.");
        }
        o.cancel();
        audit.record(cu.companyId(), cu.userId(), "OVERTIME_CANCELLED", ENTITY, o.getId(), details(o));
        if (!owner) {
            notifications.notify(cu.companyId(), List.of(o.getMembership().getUser().getId()), NotificationType.OVERTIME_CANCELLED,
                    "Se anularon horas extras a tu nombre", summary(o), ENTITY, o.getId());
        }
        return toResponse(cu, o, names(o));
    }

    // ------------------------------------------------------------------ reglas

    private OvertimeEntry build(CurrentUser cu, Membership m, OvertimeRequest req, Source source) {
        ZoneId zone = support.zone(cu.companyId());
        LocalDate today = LocalDate.now(zone);
        if (req.workDate().isBefore(today.minusDays(MAX_DAYS_BACK)) || req.workDate().isAfter(today.plusDays(MAX_DAYS_AHEAD))) {
            throw new InvalidRequestException("La fecha debe estar entre los últimos 3 meses y el próximo mes.");
        }
        LocalRange r = LocalRange.of(req.workDate(), req.startTime(), req.endTime(), zone);
        ensureFree(m, req.workDate(), r.start(), r.end(), null);
        Branch branch = req.branchId() != null ? branches.find(cu.companyId(), req.branchId())
                : branches.branchOn(m.getId(), req.workDate());
        return new OvertimeEntry(m, branch, req.workDate(), r.start(), r.end(), blankToNull(req.reason()), source, cu.userId());
    }

    /** Nadie aprueba sus propias horas; el dueño sí, porque no tiene a nadie por encima. */
    public static boolean canReview(CurrentUser cu, Long membershipId) {
        return cu.isOwner() || (cu.isManager() && !membershipId.equals(cu.membershipId()));
    }

    private static void checkNotOwn(CurrentUser cu, Long membershipId) {
        if (!canReview(cu, membershipId)) {
            throw new ForbiddenException("Tus propias horas extras las tiene que aprobar otro encargado o el dueño.");
        }
    }

    private void ensureFree(Membership m, LocalDate date, Instant start, Instant end, Long excludeId) {
        memberships.lock(m.getId());
        if (!vacations.findApproved(List.of(m.getId()), date, date).isEmpty()) {
            throw new ConflictException(name(m) + " está de vacaciones ese día.");
        }
        if (!absences.findConfirmed(List.of(m.getId()), date, date).isEmpty()) {
            throw new ConflictException(name(m) + " tiene una ausencia confirmada ese día.");
        }
        if (shifts.overlaps(m.getId(), start, end, null)) {
            throw new ConflictException("Las horas extras se superponen con un turno de " + name(m) + ".");
        }
        if (repo.overlaps(m.getId(), start, end, excludeId)) {
            throw new ConflictException(name(m) + " ya tiene horas extras en esa franja.");
        }
    }

    private static boolean canCancel(CurrentUser cu, OvertimeEntry o) {
        boolean owner = o.getMembership().getId().equals(cu.membershipId());
        if (o.getStatus() == Status.PENDING) return owner || cu.isManager();
        return o.getStatus() == Status.APPROVED && cu.isManager();
    }

    // ------------------------------------------------------------------ apoyo

    private Membership member(CurrentUser cu, Long id) {
        return memberships.findInCompany(id, cu.companyId()).orElseThrow(() -> new NotFoundException("Empleado no encontrado"));
    }

    private OvertimeEntry find(CurrentUser cu, Long id) {
        OvertimeEntry o = repo.findInCompany(id, cu.companyId()).orElseThrow(() -> new NotFoundException("Horas extras no encontradas"));
        if (!cu.isManager() && !o.getMembership().getId().equals(cu.membershipId())) {
            throw new NotFoundException("Horas extras no encontradas");
        }
        return o;
    }

    private static String name(Membership m) {
        return m.getUser().getFirstName() + " " + m.getUser().getLastName();
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private String summary(OvertimeEntry o) {
        ZoneId zone = support.zone(o.getCompanyId());
        return o.getWorkDate() + " · " + o.getStartsAt().atZone(zone).toLocalTime() + "–" + o.getEndsAt().atZone(zone).toLocalTime()
                + " (" + o.hours() + " h)" + (o.getReason() == null ? "" : " · " + o.getReason());
    }

    private Map<String, Object> details(OvertimeEntry o) {
        ZoneId zone = support.zone(o.getCompanyId());
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("employee", name(o.getMembership()));
        d.put("date", o.getWorkDate().toString());
        d.put("from", o.getStartsAt().atZone(zone).toLocalTime().toString());
        d.put("to", o.getEndsAt().atZone(zone).toLocalTime().toString());
        d.put("hours", o.hours());
        if (o.getReason() != null) d.put("reason", o.getReason());
        return d;
    }

    private Map<Long, String> names(OvertimeEntry o) {
        return names(List.of(o));
    }

    private Map<Long, String> names(Collection<OvertimeEntry> list) {
        Set<Long> ids = new HashSet<>();
        list.forEach(o -> { ids.add(o.getCreatedBy()); if (o.getReviewedBy() != null) ids.add(o.getReviewedBy()); });
        return users.findAllById(ids).stream().collect(Collectors.toMap(User::getId, u -> u.getFirstName() + " " + u.getLastName()));
    }

    private List<OvertimeResponse> toResponses(CurrentUser cu, List<OvertimeEntry> list) {
        Map<Long, String> names = names(list);
        return list.stream().map(o -> toResponse(cu, o, names)).toList();
    }

    private OvertimeResponse toResponse(CurrentUser cu, OvertimeEntry o, Map<Long, String> names) {
        ZoneId zone = support.zone(cu.companyId());
        LocalDateTime start = o.getStartsAt().atZone(zone).toLocalDateTime();
        LocalDateTime end = o.getEndsAt().atZone(zone).toLocalDateTime();
        return new OvertimeResponse(o.getId(), o.getMembership().getId(), name(o.getMembership()),
                o.getBranch() == null ? null : o.getBranch().getId(), o.getBranch() == null ? null : o.getBranch().getName(),
                o.getWorkDate(), start.toLocalTime(), end.toLocalTime(), end.toLocalDate().isAfter(o.getWorkDate()),
                o.hours(), o.getReason(), o.getStatus().name(), o.getSource().name(), names.get(o.getCreatedBy()),
                o.getCreatedAt(), o.getReviewedBy() == null ? null : names.get(o.getReviewedBy()), o.getReviewedAt(),
                o.getReviewComment(), canCancel(cu, o), canReview(cu, o.getMembership().getId()) && o.getStatus() == Status.PENDING);
    }
}
