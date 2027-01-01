package com.shiftmanager.absence;

import com.shiftmanager.absence.Absence.Kind;
import com.shiftmanager.absence.Absence.Status;
import com.shiftmanager.absence.AbsenceDtos.*;
import com.shiftmanager.audit.AuditService;
import com.shiftmanager.auth.UserRepository;
import com.shiftmanager.branch.BranchService;
import com.shiftmanager.common.error.ConflictException;
import com.shiftmanager.common.error.InvalidRequestException;
import com.shiftmanager.common.error.NotFoundException;
import com.shiftmanager.common.security.CurrentUser;
import com.shiftmanager.employee.EmployeeDeactivated;
import com.shiftmanager.employee.EmployeePromoted;
import com.shiftmanager.employee.Membership;
import com.shiftmanager.employee.MembershipRepository;
import com.shiftmanager.notification.NotificationService;
import com.shiftmanager.notification.NotificationType;
import com.shiftmanager.scheduling.SchedulingSupport;
import com.shiftmanager.scheduling.ShiftRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * Faltas y licencias. El empleado avisa que no va a ir y el encargado lo confirma, o el encargado la registra
 * directamente (también de días que ya pasaron). Al confirmar puede dejar vacantes los turnos que no empezaron; los que
 * ya empezaron siguen siendo de la persona y figuran como ausencia en las horas. Los días confirmados no admiten turnos.
 * El motivo solo lo ven la persona y los encargados: no va en los avisos ni en las vistas de los compañeros.
 */
@Service
public class AbsenceService {
    static final String ENTITY = "Absence";
    static final int MAX_DAYS = 366;
    private static final DateTimeFormatter D = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final AbsenceRepository absences;
    private final MembershipRepository memberships;
    private final BranchService branches;
    private final ShiftRepository shifts;
    private final UserRepository users;
    private final SchedulingSupport support;
    private final AuditService audit;
    private final NotificationService notifications;
    private final ApplicationEventPublisher events;
    private final com.shiftmanager.vacation.VacationRequestRepository vacations;
    private final com.shiftmanager.overtime.OvertimeRepository overtime;

    public AbsenceService(AbsenceRepository absences, MembershipRepository memberships, BranchService branches, ShiftRepository shifts,
                          UserRepository users, SchedulingSupport support, AuditService audit, NotificationService notifications,
                          ApplicationEventPublisher events, com.shiftmanager.vacation.VacationRequestRepository vacations,
                          com.shiftmanager.overtime.OvertimeRepository overtime) {
        this.overtime = overtime;
        this.vacations = vacations;
        this.absences = absences;
        this.memberships = memberships;
        this.branches = branches;
        this.shifts = shifts;
        this.users = users;
        this.support = support;
        this.audit = audit;
        this.notifications = notifications;
        this.events = events;
    }

    // ------------------------------------------------------------------ consultas

    @Transactional(readOnly = true)
    public List<AbsenceResponse> mine(CurrentUser cu) {
        return toResponses(cu, absences.findForMember(cu.membershipId()));
    }

    @Transactional(readOnly = true)
    public List<AbsenceResponse> search(CurrentUser cu, Status status, Long branchId) {
        return toResponses(cu, absences.search(cu.companyId(), status, branchId));
    }

    // ------------------------------------------------------------------ empleado

    @Transactional
    public AbsenceResponse report(CurrentUser cu, ReportRequest req) {
        if (cu.isManager()) throw new ConflictException("Los encargados no tienen horario: no hace falta avisar.");
        if (req.kind() == Kind.NO_SHOW) throw new InvalidRequestException("Elegí un motivo.");
        if (req.startsOn().isBefore(today(cu))) {
            throw new InvalidRequestException("Para un día que ya pasó, hablá con tu encargado: lo registra él.");
        }
        Membership m = member(cu, cu.membershipId());
        checkRange(m, req.startsOn(), req.endsOn(), null);
        Absence a = absences.save(new Absence(m, branches.branchOn(m.getId(), req.startsOn()), req.kind(), req.startsOn(), req.endsOn(),
                blankToNull(req.note()), Status.REPORTED, cu.userId()));
        audit.record(cu.companyId(), cu.userId(), "ABSENCE_REPORTED", ENTITY, a.getId(), details(a));
        List<Long> managers = memberships.findActiveManagers(cu.companyId()).stream().map(x -> x.getUser().getId()).toList();
        notifications.notify(cu.companyId(), managers, NotificationType.ABSENCE_REPORTED,
                name(m) + " avisó que no va a poder ir", when(a), ENTITY, a.getId());
        return toResponse(cu, a, Map.of());
    }

    /** El empleado retira su aviso mientras no se confirmó; el encargado puede anular también una confirmada. */
    @Transactional
    public AbsenceResponse cancel(CurrentUser cu, Long id) {
        Absence a = find(cu, id);
        if (!a.isOpen()) throw new ConflictException("Esa ausencia ya está cerrada.");
        boolean own = a.getMembership().getId().equals(cu.membershipId());
        if (!cu.isManager() && a.getStatus() != Status.REPORTED) {
            throw new ConflictException("Tu encargado ya la confirmó: pedile que la anule.");
        }
        a.cancel(cu.userId());
        audit.record(cu.companyId(), cu.userId(), "ABSENCE_CANCELLED", ENTITY, a.getId(), details(a));
        if (!own) tell(cu, a, NotificationType.ABSENCE_CANCELLED, "Se anuló tu ausencia", when(a));
        return toResponse(cu, a, Map.of());
    }

    // ------------------------------------------------------------------ encargado

    @Transactional
    public AbsenceResponse record(CurrentUser cu, RecordRequest req) {
        if (req.membershipId() == null) throw new InvalidRequestException("Elegí a la persona.");
        Membership m = member(cu, req.membershipId());
        if (!m.isActive()) throw new ConflictException("La persona está dada de baja.");
        if (m.getRole().manages()) throw new ConflictException("Los encargados no tienen horario: no se les registran ausencias.");
        checkNoShow(cu, req.kind(), req.endsOn());
        checkRange(m, req.startsOn(), req.endsOn(), null);
        ensureNoOvertime(m, req.kind(), req.startsOn(), req.endsOn());
        overVacation(cu, m, req.startsOn(), req.endsOn(), req.overVacation());
        Absence a = absences.save(new Absence(m, branches.branchOn(m.getId(), req.startsOn()), req.kind(), req.startsOn(), req.endsOn(),
                blankToNull(req.note()), Status.CONFIRMED, cu.userId()));
        int freed = req.freeShifts() ? free(cu, a) : 0;
        audit.record(cu.companyId(), cu.userId(), "ABSENCE_RECORDED", ENTITY, a.getId(), withFreed(details(a), freed));
        tell(cu, a, NotificationType.ABSENCE_CONFIRMED, "Se registró una ausencia tuya", when(a) + freedText(a, freed));
        return toResponse(cu, a, Map.of());
    }

    /** Corrige motivo, fechas o nota (p. ej. la licencia se alarga o vuelve antes). */
    @Transactional
    public AbsenceResponse update(CurrentUser cu, Long id, RecordRequest req) {
        Absence a = find(cu, id);
        if (a.getStatus() != Status.CONFIRMED) throw new ConflictException("Solo se corrigen ausencias confirmadas.");
        checkNoShow(cu, req.kind(), req.endsOn());
        checkRange(a.getMembership(), req.startsOn(), req.endsOn(), id);
        // Corregir solo la nota no tiene que chocar con algo que ya estaba
        if (a.getKind() != req.kind() || !a.getStartsOn().equals(req.startsOn()) || !a.getEndsOn().equals(req.endsOn())) {
            ensureNoOvertime(a.getMembership(), req.kind(), req.startsOn(), req.endsOn());
        }
        overVacation(cu, a.getMembership(), req.startsOn(), req.endsOn(), req.overVacation());
        String before = when(a);
        a.update(branches.branchOn(a.getMembership().getId(), req.startsOn()), req.kind(), req.startsOn(), req.endsOn(), blankToNull(req.note()));
        absences.flush();
        int freed = req.freeShifts() ? free(cu, a) : 0;
        Map<String, Object> d = withFreed(details(a), freed);
        d.put("before", before);
        d.put("after", when(a));
        audit.record(cu.companyId(), cu.userId(), "ABSENCE_UPDATED", ENTITY, a.getId(), d);
        if (!before.equals(when(a)) || freed > 0) {
            tell(cu, a, NotificationType.ABSENCE_CONFIRMED, "Se cambiaron las fechas de tu ausencia", when(a) + freedText(a, freed));
        }
        return toResponse(cu, a, Map.of());
    }

    @Transactional
    public AbsenceResponse review(CurrentUser cu, Long id, boolean confirm, String comment, boolean freeShifts, boolean overVacation) {
        Absence a = find(cu, id);
        if (a.getStatus() != Status.REPORTED) throw new ConflictException("El aviso ya fue resuelto.");
        if (confirm && !a.getMembership().isActive()) throw new ConflictException("La persona está dada de baja.");
        if (confirm) {
            ensureNoOvertime(a.getMembership(), a.getKind(), a.getStartsOn(), a.getEndsOn());
            overVacation(cu, a.getMembership(), a.getStartsOn(), a.getEndsOn(), overVacation);
        }
        a.review(confirm, cu.userId(), blankToNull(comment));
        int freed = confirm && freeShifts ? free(cu, a) : 0;
        Map<String, Object> d = withFreed(details(a), freed);
        if (a.getReviewComment() != null) d.put("comment", a.getReviewComment());
        audit.record(cu.companyId(), cu.userId(), confirm ? "ABSENCE_CONFIRMED" : "ABSENCE_REJECTED", ENTITY, a.getId(), d);
        tell(cu, a, confirm ? NotificationType.ABSENCE_CONFIRMED : NotificationType.ABSENCE_REJECTED,
                confirm ? "Tu encargado confirmó tu ausencia" : "Tu encargado no aceptó tu ausencia",
                when(a) + freedText(a, freed) + (a.getReviewComment() == null ? "" : " — " + a.getReviewComment()));
        return toResponse(cu, a, Map.of());
    }

    @Transactional
    public AbsenceResponse freeShifts(CurrentUser cu, Long id) {
        Absence a = find(cu, id);
        if (a.getStatus() != Status.CONFIRMED) throw new ConflictException("La ausencia no está confirmada.");
        int freed = free(cu, a);
        if (freed > 0) {
            audit.record(cu.companyId(), cu.userId(), "ABSENCE_SHIFTS_FREED", ENTITY, a.getId(), withFreed(details(a), freed));
            tell(cu, a, NotificationType.ABSENCE_CONFIRMED, "Ya no tenés turnos en tu ausencia", when(a));
        }
        return toResponse(cu, a, Map.of());
    }

    /** Baja de una persona: lo que no empezó se anula y lo que está en curso termina el día anterior. */
    @EventListener
    public void onEmployeeDeactivated(EmployeeDeactivated e) {
        closeOpen(e.by(), e.membershipId(), "Baja de la persona");
    }

    /** Pasa a encargado: los encargados no tienen horario, así que no les corresponden ausencias. */
    @EventListener
    public void onEmployeePromoted(EmployeePromoted e) {
        closeOpen(e.by(), e.membershipId(), "Pasó a ser encargado");
    }

    private void closeOpen(CurrentUser cu, Long membershipId, String reason) {
        LocalDate today = today(cu);
        for (Absence a : absences.findOpenForMember(membershipId, today, today.plusYears(10))) {
            boolean ongoing = a.getStatus() == Status.CONFIRMED && a.getStartsOn().isBefore(today);
            if (ongoing) a.endOn(today.minusDays(1)); else a.cancel(cu.userId());
            Map<String, Object> d = details(a);
            d.put("reason", reason);
            audit.record(cu.companyId(), cu.userId(), ongoing ? "ABSENCE_UPDATED" : "ABSENCE_CANCELLED", ENTITY, a.getId(), d);
        }
    }

    // ------------------------------------------------------------------ reglas

    private void checkRange(Membership m, LocalDate from, LocalDate to, Long excludeId) {
        if (to.isBefore(from)) throw new InvalidRequestException("La fecha de fin no puede ser anterior a la de inicio.");
        LocalDate today = LocalDate.now(support.zone(m.getCompany().getId()));
        if (from.isBefore(today.minusYears(1)) || from.isAfter(today.plusYears(1)) || from.plusDays(MAX_DAYS).isBefore(to)) {
            throw new InvalidRequestException("Revisá las fechas: están demasiado lejos o abarcan más de un año.");
        }
        memberships.lock(m.getId());
        absences.findOpenForMember(m.getId(), from, to).stream().filter(o -> !o.getId().equals(excludeId)).findFirst().ifPresent(o -> {
            throw new ConflictException("Ya hay una ausencia " + (o.getStatus() == Status.REPORTED ? "avisada" : "registrada")
                    + " en esas fechas: " + when(o).toLowerCase(Locale.ROOT) + ".");
        });
    }

    /** Un día no puede ser ausencia y vacaciones a la vez: si el encargado lo acepta, esos días dejan de ser vacaciones. */
    private void overVacation(CurrentUser cu, Membership m, LocalDate from, LocalDate to, boolean accepted) {
        memberships.lock(m.getId());
        var taken = vacations.findApproved(List.of(m.getId()), from, to);
        if (taken.isEmpty()) return;
        if (!accepted) {
            var v = taken.getFirst();
            throw new ConflictException(name(m) + " tiene vacaciones aprobadas del " + v.getStartsOn().format(D) + " al " + v.getEndsOn().format(D)
                    + ". Si registrás la ausencia, los días que coinciden dejan de contar como vacaciones; el resto se mantiene.", "ON_VACATION");
        }
        events.publishEvent(new AbsenceOverVacation(cu, m.getId(), from, to));
    }

    /**
     * Horas extras aprobadas esos días: contarían como trabajadas estando ausente. Las que ya hizo el primer día valen
     * (trabajó y después se fue), salvo que se registre que faltó sin avisar.
     */
    private void ensureNoOvertime(Membership m, Kind kind, LocalDate from, LocalDate to) {
        memberships.lock(m.getId());
        Instant now = Instant.now();
        overtime.findApproved(m.getId(), from, to).stream()
                .filter(o -> kind == Kind.NO_SHOW || !o.getWorkDate().equals(from) || o.getEndsAt().isAfter(now))
                .findFirst().ifPresent(o -> {
                    throw new ConflictException(name(m) + " tiene horas extras aprobadas el " + o.getWorkDate().format(D)
                            + ". Anulalas antes, en «Horas».");
                });
    }

    private void checkNoShow(CurrentUser cu, Kind kind, LocalDate to) {
        if (kind == Kind.NO_SHOW && to.isAfter(today(cu))) {
            throw new InvalidRequestException("«Faltó sin avisar» es para días que ya pasaron o para hoy.");
        }
    }

    /** Libera los turnos sin empezar de esos días (ShiftService) y dice cuántos eran. */
    private int free(CurrentUser cu, Absence a) {
        memberships.lock(a.getMembership().getId());
        int count = shiftsInRange(cu, a);
        if (count > 0) events.publishEvent(new AbsenceShiftsFreed(cu, a.getMembership().getId(), a.getStartsOn(), a.getEndsOn()));
        return count;
    }

    private int shiftsInRange(CurrentUser cu, Absence a) {
        LocalDate today = today(cu);
        if (a.getEndsOn().isBefore(today)) return 0;
        Instant now = Instant.now();
        return (int) shifts.findLiveForMember(a.getMembership().getId(), a.getStartsOn(), a.getEndsOn()).stream()
                .filter(x -> x.isDayOff() ? !x.getWorkDate().isBefore(today) : x.getStartsAt().isAfter(now)).count();
    }

    // ------------------------------------------------------------------ apoyo

    private void tell(CurrentUser cu, Absence a, NotificationType type, String title, String body) {
        notifications.notify(cu.companyId(), List.of(a.getMembership().getUser().getId()), type, title, body, ENTITY, a.getId());
    }

    private LocalDate today(CurrentUser cu) {
        return LocalDate.now(support.zone(cu.companyId()));
    }

    private Membership member(CurrentUser cu, Long id) {
        return memberships.findInCompany(id, cu.companyId()).orElseThrow(() -> new NotFoundException("Empleado no encontrado"));
    }

    private Absence find(CurrentUser cu, Long id) {
        return absences.findInCompany(id, cu.companyId())
                .filter(a -> cu.isManager() || a.getMembership().getId().equals(cu.membershipId()))
                .orElseThrow(() -> new NotFoundException("Ausencia no encontrada"));
    }

    private static String name(Membership m) {
        return m.getUser().getFirstName() + " " + m.getUser().getLastName();
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static String when(Absence a) {
        return a.days() == 1 ? "El " + a.getStartsOn().format(D)
                : "Del " + a.getStartsOn().format(D) + " al " + a.getEndsOn().format(D) + " (" + a.days() + " días)";
    }

    private static String freedText(Absence a, int freed) {
        return freed > 0 ? ". Ya no tenés turnos " + (a.days() == 1 ? "ese día" : "esos días") : "";
    }

    private static Map<String, Object> withFreed(Map<String, Object> d, int freed) {
        if (freed > 0) d.put("freedShifts", freed);
        return d;
    }

    private static Map<String, Object> details(Absence a) {
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("employee", name(a.getMembership()));
        d.put("membershipId", a.getMembership().getId());
        d.put("kind", a.getKind().name());
        d.put("from", a.getStartsOn().toString());
        d.put("to", a.getEndsOn().toString());
        d.put("days", a.days());
        return d;
    }

    private List<AbsenceResponse> toResponses(CurrentUser cu, List<Absence> list) {
        Map<Long, String> names = new HashMap<>();
        users.findAllById(list.stream().map(Absence::getReviewedBy).filter(Objects::nonNull).distinct().toList())
                .forEach(u -> names.put(u.getId(), u.getFirstName() + " " + u.getLastName()));
        return list.stream().map(a -> toResponse(cu, a, names)).toList();
    }

    private AbsenceResponse toResponse(CurrentUser cu, Absence a, Map<Long, String> names) {
        String reviewer = a.getReviewedBy() == null ? null : names.containsKey(a.getReviewedBy()) ? names.get(a.getReviewedBy())
                : users.findById(a.getReviewedBy()).map(u -> u.getFirstName() + " " + u.getLastName()).orElse(null);
        return new AbsenceResponse(a.getId(), a.getMembership().getId(), name(a.getMembership()),
                a.getBranch() == null ? null : a.getBranch().getId(), a.getBranch() == null ? null : a.getBranch().getName(),
                a.getKind().name(), a.getStartsOn(), a.getEndsOn(), a.days(), a.getStatus().name(), a.getNote(), a.getReviewComment(),
                reviewer, a.getCreatedAt(), cu.isManager() && a.isOpen() ? shiftsInRange(cu, a) : 0);
    }
}
