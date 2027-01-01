package com.shiftmanager.vacation;

import com.shiftmanager.audit.AuditService;
import com.shiftmanager.auth.UserRepository;
import com.shiftmanager.branch.Branch;
import com.shiftmanager.branch.BranchRepository;
import com.shiftmanager.branch.BranchService;
import com.shiftmanager.common.error.ConflictException;
import com.shiftmanager.common.error.InvalidRequestException;
import com.shiftmanager.common.error.NotFoundException;
import com.shiftmanager.common.security.CurrentUser;
import com.shiftmanager.employee.Membership;
import com.shiftmanager.employee.MembershipRepository;
import com.shiftmanager.notification.NotificationService;
import com.shiftmanager.notification.NotificationType;
import com.shiftmanager.scheduling.SchedulingSupport;
import com.shiftmanager.scheduling.ShiftRepository;
import com.shiftmanager.vacation.VacationDtos.*;
import com.shiftmanager.vacation.VacationRequest.Status;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * Vacaciones. El dueño o el encargado abre períodos (de una sucursal o de todas) y define cuántas personas de cada
 * sucursal pueden estar de vacaciones a la vez (branches.max_on_vacation). El empleado pide un rango de días corridos
 * dentro de un período; un pedido pendiente o aprobado ocupa su lugar (reserva quien pide primero). Entre sucursales
 * distintas no hay límite. Las aprobadas bloquean la asignación de turnos (ShiftService) y avisan si ya había turnos.
 */
@Service
public class VacationService {
    static final String ENTITY = "Vacation";
    static final String PERIOD = "VacationPeriod";
    private static final DateTimeFormatter D = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final VacationPeriodRepository periods;
    private final VacationRequestRepository requests;
    private final MembershipRepository memberships;
    private final BranchService branchService;
    private final BranchRepository branches;
    private final ShiftRepository shifts;
    private final UserRepository users;
    private final SchedulingSupport support;
    private final AuditService audit;
    private final NotificationService notifications;
    private final JdbcTemplate db;
    private final org.springframework.context.ApplicationEventPublisher events;
    private final com.shiftmanager.absence.AbsenceRepository absences;
    private final com.shiftmanager.overtime.OvertimeRepository overtime;

    public VacationService(VacationPeriodRepository periods, VacationRequestRepository requests, MembershipRepository memberships,
                           BranchService branchService, BranchRepository branches, ShiftRepository shifts, UserRepository users,
                           SchedulingSupport support, AuditService audit, NotificationService notifications, JdbcTemplate db,
                           org.springframework.context.ApplicationEventPublisher events, com.shiftmanager.absence.AbsenceRepository absences,
                           com.shiftmanager.overtime.OvertimeRepository overtime) {
        this.overtime = overtime;
        this.absences = absences;
        this.events = events;
        this.periods = periods;
        this.requests = requests;
        this.memberships = memberships;
        this.branchService = branchService;
        this.branches = branches;
        this.shifts = shifts;
        this.users = users;
        this.support = support;
        this.audit = audit;
        this.notifications = notifications;
        this.db = db;
    }

    // ------------------------------------------------------------------ períodos y cupo (encargado)

    @Transactional(readOnly = true)
    public List<PeriodResponse> periods(CurrentUser cu) {
        return periods.findByCompany(cu.companyId()).stream().map(PeriodResponse::from).toList();
    }

    @Transactional
    public PeriodResponse createPeriod(CurrentUser cu, PeriodRequest req) {
        VacationPeriod p = new VacationPeriod(cu.companyId());
        fill(cu, p, req);
        periods.save(p);
        audit.record(cu.companyId(), cu.userId(), "VACATION_PERIOD_CREATED", PERIOD, p.getId(), periodDetails(p));
        return PeriodResponse.from(p);
    }

    @Transactional
    public PeriodResponse updatePeriod(CurrentUser cu, Long id, PeriodRequest req) {
        VacationPeriod p = period(cu, id);
        fill(cu, p, req);
        audit.record(cu.companyId(), cu.userId(), "VACATION_PERIOD_UPDATED", PERIOD, p.getId(), periodDetails(p));
        return PeriodResponse.from(p);
    }

    /** Cerrar un período: no se pueden hacer pedidos nuevos; los ya hechos siguen como están. */
    @Transactional
    public PeriodResponse setPeriodActive(CurrentUser cu, Long id, boolean active) {
        VacationPeriod p = period(cu, id);
        if (p.isActive() != active) {
            p.setActive(active);
            audit.record(cu.companyId(), cu.userId(), active ? "VACATION_PERIOD_OPENED" : "VACATION_PERIOD_CLOSED", PERIOD, id,
                    Map.of("name", p.getName()));
        }
        return PeriodResponse.from(p);
    }

    @Transactional(readOnly = true)
    public List<CapacityResponse> capacity(CurrentUser cu) {
        return branches.findByCompanyIdAndActiveTrueOrderByNameAsc(cu.companyId()).stream()
                .map(b -> new CapacityResponse(b.getId(), b.getName(), b.getMaxOnVacation())).toList();
    }

    @Transactional
    public CapacityResponse setCapacity(CurrentUser cu, Long branchId, int max) {
        Branch b = branchService.find(cu.companyId(), branchId);
        int before = b.getMaxOnVacation();
        if (before != max) {
            b.setMaxOnVacation(max);
            audit.record(cu.companyId(), cu.userId(), "VACATION_CAPACITY_UPDATED", "Branch", b.getId(),
                    Map.of("branch", b.getName(), "maxOnVacation", before + " → " + max));
        }
        return new CapacityResponse(b.getId(), b.getName(), b.getMaxOnVacation());
    }

    // ------------------------------------------------------------------ consultas

    @Transactional(readOnly = true)
    public List<VacationResponse> mine(CurrentUser cu) {
        return toResponses(cu, requests.findForMember(cu.membershipId()));
    }

    @Transactional(readOnly = true)
    public List<VacationResponse> search(CurrentUser cu, Status status, Long branchId) {
        return toResponses(cu, requests.search(cu.companyId(), status, branchId));
    }

    /** Para pedir: períodos abiertos de la sucursal propia y los días ya ocupados en ella (sin nombres ajenos). */
    @Transactional(readOnly = true)
    public Board board(CurrentUser cu) {
        LocalDate today = today(cu);
        Branch b = branchService.branchOn(cu.membershipId(), today);
        if (b == null) return new Board(null, null, 1, List.of(), List.of());
        List<PeriodResponse> open = periods.findByCompany(cu.companyId()).stream()
                .filter(p -> p.isActive() && !p.getEndsOn().isBefore(today) && p.appliesTo(b))
                .sorted(Comparator.comparing(VacationPeriod::getStartsOn)).map(PeriodResponse::from).toList();
        // Hasta el final del período abierto más lejano (o un año, si no hay)
        LocalDate until = open.stream().map(PeriodResponse::endsOn).max(Comparator.naturalOrder()).orElse(today.plusYears(1));
        List<Occupied> occupied = requests.findOpenInBranch(b.getId(), today, until).stream()
                .map(r -> new Occupied(r.getStartsOn(), r.getEndsOn(), r.getStatus().name(),
                        r.getMembership().getId().equals(cu.membershipId()))).toList();
        return new Board(b.getId(), b.getName(), b.getMaxOnVacation(), open, occupied);
    }

    /** Vacaciones aprobadas de esas personas en el rango (planilla, alertas). */
    @Transactional(readOnly = true)
    public List<VacationRange> approved(Collection<Long> membershipIds, LocalDate from, LocalDate to) {
        if (membershipIds.isEmpty()) return List.of();
        return requests.findApproved(membershipIds, from, to).stream()
                .map(r -> new VacationRange(r.getMembership().getId(), r.getStartsOn(), r.getEndsOn())).toList();
    }

    // ------------------------------------------------------------------ pedidos

    @Transactional
    public VacationResponse request(CurrentUser cu, CreateRequest req) {
        if (cu.isManager()) throw new ConflictException("Los encargados no piden vacaciones desde acá.");
        Membership m = member(cu, cu.membershipId());
        VacationPeriod p = period(cu, req.periodId());
        LocalDate from = req.startsOn(), to = req.endsOn();
        if (to.isBefore(from)) throw new InvalidRequestException("La fecha de fin no puede ser anterior a la de inicio.");
        if (!p.isActive()) throw new ConflictException("El período «" + p.getName() + "» está cerrado.");
        if (!p.covers(from, to)) {
            throw new InvalidRequestException("Elegí días dentro del período «" + p.getName() + "» (del "
                    + p.getStartsOn().format(D) + " al " + p.getEndsOn().format(D) + ").");
        }
        if (from.isBefore(today(cu))) throw new InvalidRequestException("Las vacaciones no pueden empezar en un día que ya pasó.");
        Branch b = branchService.branchOn(m.getId(), from);
        if (b == null) throw new ConflictException("No tenés una sucursal asignada.");
        if (!p.appliesTo(b)) throw new ConflictException("Ese período no es para tu sucursal.");
        long days = java.time.temporal.ChronoUnit.DAYS.between(from, to) + 1;
        if (p.getMinDays() != null && days < p.getMinDays()) {
            throw new InvalidRequestException("En este período se piden al menos " + p.getMinDays() + " días.");
        }
        if (p.getMaxDays() != null && days > p.getMaxDays()) {
            throw new InvalidRequestException("En este período se pueden pedir hasta " + p.getMaxDays() + " días.");
        }
        memberships.lock(m.getId());
        if (!requests.findOpenForMember(m.getId(), from, to).isEmpty()) {
            throw new ConflictException("Ya tenés un pedido de vacaciones que se superpone con esas fechas.");
        }
        ensureRoom(b, from, to, null);

        VacationRequest r = requests.save(new VacationRequest(m, b, p, from, to, blankToNull(req.note())));
        audit.record(cu.companyId(), cu.userId(), "VACATION_REQUESTED", ENTITY, r.getId(), details(r));
        List<Long> managers = memberships.findActiveManagers(cu.companyId()).stream().map(x -> x.getUser().getId()).toList();
        notifications.notify(cu.companyId(), managers, NotificationType.VACATION_REQUESTED,
                name(m) + " pidió vacaciones", summary(r), ENTITY, r.getId());
        return toResponse(cu, r, Map.of());
    }

    @Transactional
    public VacationResponse review(CurrentUser cu, Long id, boolean approve, String comment, boolean freeShifts) {
        VacationRequest r = find(cu, id);
        if (r.getStatus() != Status.PENDING) throw new ConflictException("El pedido ya fue resuelto.");
        if (approve) {
            if (!r.getMembership().isActive()) throw new ConflictException("La persona está dada de baja.");
            memberships.lock(r.getMembership().getId());
            absences.findConfirmed(List.of(r.getMembership().getId()), r.getStartsOn(), r.getEndsOn()).stream().findFirst().ifPresent(a -> {
                throw new ConflictException(name(r.getMembership()) + " tiene una ausencia confirmada del " + a.getStartsOn().format(D) + " al "
                        + a.getEndsOn().format(D) + ", dentro de esas vacaciones. Corregila antes, en «Ausencias», o rechazá el pedido.");
            });
            overtime.findApproved(r.getMembership().getId(), r.getStartsOn(), r.getEndsOn()).stream().findFirst().ifPresent(o -> {
                throw new ConflictException(name(r.getMembership()) + " tiene horas extras aprobadas el " + o.getWorkDate().format(D)
                        + ", dentro de esas vacaciones. Anulalas antes, en «Horas», o rechazá el pedido.");
            });
            ensureRoom(r.getBranch(), r.getStartsOn(), r.getEndsOn(), r.getId());
        }
        r.review(approve, cu.userId(), blankToNull(comment));
        Map<String, Object> d = details(r);
        int freed = approve && freeShifts ? free(cu, r) : 0;
        if (freed > 0) d.put("freedShifts", freed);
        if (r.getReviewComment() != null) d.put("comment", r.getReviewComment());
        audit.record(cu.companyId(), cu.userId(), approve ? "VACATION_APPROVED" : "VACATION_REJECTED", ENTITY, r.getId(), d);
        notifications.notify(cu.companyId(), List.of(r.getMembership().getUser().getId()),
                approve ? NotificationType.VACATION_APPROVED : NotificationType.VACATION_REJECTED,
                approve ? "Se aprobaron tus vacaciones" : "Se rechazó tu pedido de vacaciones",
                summary(r) + (freed > 0 ? ". Ya no tenés turnos esos días" : "") + (r.getReviewComment() == null ? "" : " — " + r.getReviewComment()), ENTITY, r.getId());
        return toResponse(cu, r, Map.of());
    }

    /** Deja vacantes los turnos que quedaron encima de unas vacaciones ya aprobadas. */
    @Transactional
    public VacationResponse freeShifts(CurrentUser cu, Long id) {
        VacationRequest r = find(cu, id);
        if (r.getStatus() != Status.APPROVED) throw new ConflictException("Las vacaciones no están aprobadas.");
        int freed = free(cu, r);
        if (freed > 0) {
            Map<String, Object> d = details(r);
            d.put("freedShifts", freed);
            audit.record(cu.companyId(), cu.userId(), "VACATION_SHIFTS_FREED", ENTITY, r.getId(), d);
            notifications.notify(cu.companyId(), List.of(r.getMembership().getUser().getId()), NotificationType.VACATION_APPROVED,
                    "Ya no tenés turnos en tus vacaciones", summary(r), ENTITY, r.getId());
        }
        return toResponse(cu, r, Map.of());
    }

    /** Libera los turnos sin empezar de esos días (ShiftService) y dice cuántos eran. */
    private int free(CurrentUser cu, VacationRequest r) {
        Long member = r.getMembership().getId();
        memberships.lock(member);
        int count = shiftsInRange(cu, r);
        if (count > 0) events.publishEvent(new VacationShiftsFreed(cu, member, r.getStartsOn(), r.getEndsOn()));
        return count;
    }

    private int shiftsInRange(CurrentUser cu, VacationRequest r) {
        LocalDate today = today(cu);
        java.time.Instant now = java.time.Instant.now();
        return (int) shifts.findLiveForMember(r.getMembership().getId(), r.getStartsOn(), r.getEndsOn()).stream()
                .filter(x -> x.isDayOff() ? !x.getWorkDate().isBefore(today) : x.getStartsAt().isAfter(now)).count();
    }

    /** El empleado cancela su pedido pendiente; el encargado puede anular uno pendiente o aprobado. */
    @Transactional
    public VacationResponse cancel(CurrentUser cu, Long id) {
        VacationRequest r = find(cu, id);
        boolean own = r.getMembership().getId().equals(cu.membershipId());
        if (!r.isOpen()) throw new ConflictException("El pedido ya está cerrado.");
        if (!cu.isManager() && (!own || r.getStatus() != Status.PENDING)) {
            throw new ConflictException("Las vacaciones ya aprobadas solo las puede anular el encargado.");
        }
        r.cancel(cu.userId());
        audit.record(cu.companyId(), cu.userId(), "VACATION_CANCELLED", ENTITY, r.getId(), details(r));
        if (!own) {
            notifications.notify(cu.companyId(), List.of(r.getMembership().getUser().getId()), NotificationType.VACATION_CANCELLED,
                    "Se anularon tus vacaciones", summary(r), ENTITY, r.getId());
        }
        return toResponse(cu, r, Map.of());
    }

    /** Baja de una persona: sus pedidos dejan de ocupar lugar; si ya estaba de vacaciones, terminan el día anterior. */
    @org.springframework.context.event.EventListener
    public void onEmployeeDeactivated(com.shiftmanager.employee.EmployeeDeactivated e) {
        closeOpen(e.by(), e.membershipId(), "Baja de la persona", false);
    }

    /** Pasa a encargado: los encargados no piden vacaciones desde acá, así que dejan de ocupar lugar igual que en la baja. */
    @org.springframework.context.event.EventListener
    public void onEmployeePromoted(com.shiftmanager.employee.EmployeePromoted e) {
        closeOpen(e.by(), e.membershipId(), "Pasó a ser encargado", true);
    }

    private void closeOpen(CurrentUser cu, Long membershipId, String reason, boolean tell) {
        LocalDate today = today(cu);
        for (VacationRequest r : requests.findOpenForMember(membershipId, today, today.plusYears(10))) {
            Map<String, Object> d = details(r);
            d.put("reason", reason);
            if (tell) {
                notifications.notify(cu.companyId(), List.of(r.getMembership().getUser().getId()), NotificationType.VACATION_CANCELLED,
                        "Tus vacaciones ya no figuran en la app", summary(r) + ". Ahora sos encargado: coordinalas con el dueño", ENTITY, r.getId());
            }
            if (r.getStatus() == Status.APPROVED && r.getStartsOn().isBefore(today)) {
                r.endOn(today.minusDays(1));
                d.put("to", r.getEndsOn().toString());
                d.put("days", r.days());
                audit.record(cu.companyId(), cu.userId(), "VACATION_SHORTENED", ENTITY, r.getId(), d);
            } else {
                r.cancel(cu.userId());
                audit.record(cu.companyId(), cu.userId(), "VACATION_CANCELLED", ENTITY, r.getId(), d);
            }
        }
    }

    /** Una ausencia confirmada encima de vacaciones aprobadas: esos días se descuentan y lo demás queda (puede partirse en dos). */
    @org.springframework.context.event.EventListener
    public void onAbsenceOverVacation(com.shiftmanager.absence.AbsenceOverVacation e) {
        CurrentUser cu = e.by();
        for (VacationRequest r : requests.findApproved(List.of(e.membershipId()), e.from(), e.to())) {
            Map<String, Object> d = details(r);
            d.put("reason", "Ausencia en esos días");
            LocalDate end = r.getEndsOn();
            boolean before = r.getStartsOn().isBefore(e.from()), after = end.isAfter(e.to());
            if (!before && !after) {
                r.cancel(cu.userId());
            } else if (before) {
                r.endOn(e.from().minusDays(1));
                if (after) {
                    VacationRequest rest = new VacationRequest(r.getMembership(), r.getBranch(), r.getPeriod(), e.to().plusDays(1), end, r.getNote());
                    rest.review(true, cu.userId(), r.getReviewComment());
                    requests.save(rest);
                }
            } else {
                r.startOn(e.to().plusDays(1));
            }
            boolean gone = !before && !after;
            audit.record(cu.companyId(), cu.userId(), gone ? "VACATION_CANCELLED" : "VACATION_SHORTENED", ENTITY, r.getId(), d);
            notifications.notify(cu.companyId(), List.of(r.getMembership().getUser().getId()), NotificationType.VACATION_CANCELLED,
                    gone ? "Se anularon tus vacaciones" : "Cambiaron tus vacaciones",
                    "Del " + e.from().format(D) + " al " + e.to().format(D) + " tenés una ausencia: esos días no cuentan como vacaciones", ENTITY, r.getId());
        }
    }

    // ------------------------------------------------------------------ reglas

    /**
     * Cupo de la sucursal: ningún día del rango puede quedar con más personas de vacaciones (pedidos pendientes o
     * aprobados) que branches.max_on_vacation. Bloquea la fila de la sucursal para que dos pedidos simultáneos no
     * tomen el mismo lugar.
     */
    private void ensureRoom(Branch b, LocalDate from, LocalDate to, Long excludeId) {
        db.queryForObject("select id from branches where id = ? for update", Long.class, b.getId());
        int max = b.getMaxOnVacation();
        List<VacationRequest> others = requests.findOpenInBranch(b.getId(), from, to).stream()
                .filter(o -> !o.getId().equals(excludeId)).toList();
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
            LocalDate day = d;
            long taken = others.stream().filter(o -> !day.isBefore(o.getStartsOn()) && !day.isAfter(o.getEndsOn())).count();
            if (taken >= max) {
                throw new ConflictException("El " + day.format(D) + " ya hay " + (max == 1 ? "otra persona" : taken + " personas")
                        + " de vacaciones en " + b.getName() + ". Elegí otras fechas.");
            }
        }
    }

    private void fill(CurrentUser cu, VacationPeriod p, PeriodRequest req) {
        if (req.endsOn().getYear() > 2100) throw new InvalidRequestException("Fecha inválida: revisá el año.");
        if (req.endsOn().isBefore(req.startsOn())) throw new InvalidRequestException("La fecha de fin no puede ser anterior a la de inicio.");
        if (req.minDays() != null && req.maxDays() != null && req.minDays() > req.maxDays()) {
            throw new InvalidRequestException("El mínimo de días no puede superar al máximo.");
        }
        Branch b = req.branchId() == null ? null : branchService.find(cu.companyId(), req.branchId());
        p.update(b, req.name(), req.startsOn(), req.endsOn(), req.minDays(), req.maxDays());
    }

    // ------------------------------------------------------------------ apoyo

    private LocalDate today(CurrentUser cu) {
        return LocalDate.now(support.zone(cu.companyId()));
    }

    private Membership member(CurrentUser cu, Long id) {
        return memberships.findInCompany(id, cu.companyId()).orElseThrow(() -> new NotFoundException("Empleado no encontrado"));
    }

    private VacationPeriod period(CurrentUser cu, Long id) {
        return periods.findInCompany(id, cu.companyId()).orElseThrow(() -> new NotFoundException("Período no encontrado"));
    }

    private VacationRequest find(CurrentUser cu, Long id) {
        VacationRequest r = requests.findInCompany(id, cu.companyId()).orElseThrow(() -> new NotFoundException("Pedido no encontrado"));
        if (!cu.isManager() && !r.getMembership().getId().equals(cu.membershipId())) {
            throw new NotFoundException("Pedido no encontrado");
        }
        return r;
    }

    private static String name(Membership m) {
        return m.getUser().getFirstName() + " " + m.getUser().getLastName();
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static String summary(VacationRequest r) {
        return "Del " + r.getStartsOn().format(D) + " al " + r.getEndsOn().format(D) + " (" + r.days() + " días)";
    }

    private static Map<String, Object> details(VacationRequest r) {
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("employee", name(r.getMembership()));
        d.put("membershipId", r.getMembership().getId());
        d.put("branch", r.getBranch().getName());
        d.put("from", r.getStartsOn().toString());
        d.put("to", r.getEndsOn().toString());
        d.put("days", r.days());
        return d;
    }

    private static Map<String, Object> periodDetails(VacationPeriod p) {
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("name", p.getName());
        d.put("branch", p.getBranch() == null ? "Todas" : p.getBranch().getName());
        d.put("from", p.getStartsOn().toString());
        d.put("to", p.getEndsOn().toString());
        if (p.getMinDays() != null) d.put("minDays", p.getMinDays());
        if (p.getMaxDays() != null) d.put("maxDays", p.getMaxDays());
        return d;
    }

    private List<VacationResponse> toResponses(CurrentUser cu, List<VacationRequest> list) {
        Set<Long> reviewers = new HashSet<>();
        list.forEach(r -> { if (r.getReviewedBy() != null) reviewers.add(r.getReviewedBy()); });
        Map<Long, String> names = new HashMap<>();
        users.findAllById(reviewers).forEach(u -> names.put(u.getId(), u.getFirstName() + " " + u.getLastName()));
        return list.stream().map(r -> toResponse(cu, r, names)).toList();
    }

    private VacationResponse toResponse(CurrentUser cu, VacationRequest r, Map<Long, String> names) {
        String reviewer = r.getReviewedBy() == null ? null : names.containsKey(r.getReviewedBy()) ? names.get(r.getReviewedBy())
                : users.findById(r.getReviewedBy()).map(u -> u.getFirstName() + " " + u.getLastName()).orElse(null);
        int inRange = cu.isManager() && r.isOpen()
                ? shiftsInRange(cu, r) : 0;
        return new VacationResponse(r.getId(), r.getMembership().getId(), name(r.getMembership()), r.getBranch().getId(),
                r.getBranch().getName(), r.getPeriod().getId(), r.getPeriod().getName(), r.getStartsOn(), r.getEndsOn(),
                r.days(), r.getStatus().name(), r.getNote(), r.getReviewComment(), reviewer, r.getReviewedAt(),
                r.getCreatedAt(), inRange);
    }
}
