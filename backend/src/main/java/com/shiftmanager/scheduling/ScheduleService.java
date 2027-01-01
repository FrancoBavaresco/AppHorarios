package com.shiftmanager.scheduling;

import com.shiftmanager.audit.AuditService;
import com.shiftmanager.audit.AuditService.AuditEntry;
import com.shiftmanager.auth.User;
import com.shiftmanager.auth.UserRepository;
import com.shiftmanager.branch.Branch;
import com.shiftmanager.branch.BranchAssignment;
import com.shiftmanager.branch.BranchAssignmentRepository;
import com.shiftmanager.branch.BranchService;
import com.shiftmanager.common.error.ConflictException;
import com.shiftmanager.common.error.NotFoundException;
import com.shiftmanager.common.security.CurrentUser;
import com.shiftmanager.employee.EmployeeProfile;
import com.shiftmanager.employee.EmployeeProfileRepository;
import com.shiftmanager.employee.MembershipRepository;
import com.shiftmanager.notification.NotificationService;
import com.shiftmanager.notification.NotificationType;
import com.shiftmanager.scheduling.SchedulingDtos.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/** RF-03/RF-04: calendarios mensuales, publicación con versiones e historial. */
@Service
public class ScheduleService {
    private final ScheduleRepository schedules;
    private final ScheduleVersionRepository versions;
    private final ShiftRepository shifts;
    private final ShiftService shiftService;
    private final ShiftTypeService shiftTypes;
    private final MembershipRepository memberships;
    private final UserRepository users;
    private final EmployeeProfileRepository profiles;
    private final SchedulingSupport support;
    private final AuditService audit;
    private final NotificationService notifications;
    private final JsonMapper json;
    private final BranchService branches;
    private final BranchAssignmentRepository assignments;
    private final com.shiftmanager.vacation.VacationRequestRepository vacations;
    private final com.shiftmanager.absence.AbsenceRepository absences;

    public ScheduleService(ScheduleRepository schedules, ScheduleVersionRepository versions, ShiftRepository shifts,
                           ShiftService shiftService, ShiftTypeService shiftTypes, MembershipRepository memberships,
                           UserRepository users, EmployeeProfileRepository profiles, SchedulingSupport support, AuditService audit,
                           NotificationService notifications, JsonMapper json,
                           BranchService branches, BranchAssignmentRepository assignments, com.shiftmanager.vacation.VacationRequestRepository vacations,
                           com.shiftmanager.absence.AbsenceRepository absences) {
        this.absences = absences;
        this.vacations = vacations;
        this.schedules = schedules;
        this.versions = versions;
        this.shifts = shifts;
        this.shiftService = shiftService;
        this.shiftTypes = shiftTypes;
        this.memberships = memberships;
        this.users = users;
        this.profiles = profiles;
        this.support = support;
        this.audit = audit;
        this.notifications = notifications;
        this.json = json;
        this.branches = branches;
        this.assignments = assignments;
    }

    @Transactional(readOnly = true)
    public List<ScheduleSummary> list(CurrentUser cu, Long branchId) {
        List<Schedule> all = branchId == null ? schedules.findByCompany(cu.companyId())
                : schedules.findByBranch(cu.companyId(), branches.find(cu.companyId(), branchId).getId());
        return all.stream()
                .filter(s -> cu.isManager() || s.isPublished()) // los empleados solo ven lo publicado
                .map(ScheduleSummary::from).toList();
    }

    @Transactional
    public CreateScheduleResponse create(CurrentUser cu, CreateScheduleRequest req) {
        YearMonth period = YearMonth.of(req.year(), req.month());
        Branch branch = branches.resolve(cu.companyId(), req.branchId());
        if (!branch.isActive()) throw new ConflictException("La sucursal está desactivada.");
        if (schedules.findByBranchAndPeriod(branch.getId(), (short) period.getYear(), (short) period.getMonthValue()).isPresent()) {
            throw new ConflictException("Ya existe el calendario de " + SchedulingSupport.monthLabel(period) + " en " + branch.getName() + ".");
        }
        Schedule s = schedules.save(new Schedule(branch, period, cu.userId()));
        audit.record(cu.companyId(), cu.userId(), "SCHEDULE_CREATED", SchedulingSupport.AUDIT_ENTITY, s.getId(),
                Map.of("period", period.toString(), "branch", branch.getName(), "copyPreviousMonth", req.copyPreviousMonth()));

        CopyResult copied = null;
        if (req.copyPreviousMonth()) {
            YearMonth prev = period.minusMonths(1);
            copied = schedules.findByBranchAndPeriod(branch.getId(), (short) prev.getYear(), (short) prev.getMonthValue())
                    .map(p -> shiftService.copyPreviousMonth(cu, s, p))
                    .orElse(new CopyResult(0, 0, List.of("No existe el calendario de " + SchedulingSupport.monthLabel(prev) + ".")));
        }
        return new CreateScheduleResponse(ScheduleSummary.from(s), copied);
    }

    @Transactional(readOnly = true)
    public ScheduleDetail detail(CurrentUser cu, Long id) {
        Schedule s = visible(cu, id);
        ZoneId zone = support.zone(cu.companyId());
        List<Shift> live = shifts.findLiveBySchedule(s.getId());
        Plan plan = planEmployees(cu, s, live);
        List<PlanEmployee> employees = plan.rows();

        LocalDate first = s.period().atDay(1), last = s.period().atEndOfMonth();
        List<Long> ids = java.util.stream.Stream.concat(employees.stream(), plan.candidates().stream())
                .map(PlanEmployee::membershipId).toList();
        Map<Long, String> branchBySchedule = new HashMap<>();
        List<ExternalShift> elsewhere = ids.isEmpty() ? List.of()
                : shifts.findElsewhere(ids, s.getId(), first, last).stream().map(x -> {
                    String branchName = branchBySchedule.computeIfAbsent(x.getScheduleId(),
                            sid -> schedules.findById(sid).map(o -> o.getBranch().getName()).orElse(""));
                    return new ExternalShift(x.getMembership().getId(), x.getWorkDate(), branchName,
                            x.isDayOff() ? null : x.getStartsAt().atZone(zone).toLocalTime(),
                            x.isDayOff() ? null : x.getEndsAt().atZone(zone).toLocalTime(), x.isDayOff(),
                            SplitTimes.local(x.getBreakStartsAt(), zone), SplitTimes.local(x.getBreakEndsAt(), zone));
                }).toList();

        return new ScheduleDetail(ScheduleSummary.from(s), zone.getId(),
                live.stream().map(x -> ShiftResponse.from(x, zone)).toList(), employees,
                shiftTypes.list(cu.companyId()).stream().map(ShiftTypeResponse::from).toList(), elsewhere, plan.candidates(),
                ids.isEmpty() ? List.of() : vacations.findApproved(ids, first, last).stream()
                        .map(v -> new com.shiftmanager.vacation.VacationDtos.VacationRange(v.getMembership().getId(), v.getStartsOn(), v.getEndsOn()))
                        .toList(),
                ids.isEmpty() ? List.of() : absences.findConfirmed(ids, first, last).stream()
                        .map(a -> new com.shiftmanager.absence.AbsenceDtos.AbsenceRange(a.getMembership().getId(), a.getStartsOn(), a.getEndsOn(), a.getKind().name()))
                        .toList(),
                s.getBranch().getOpeningHours(), s.getBranch().getOpeningHistory(),
                s.getBranch().getSpecialSeasons());
    }

    private record Plan(List<PlanEmployee> rows, List<PlanEmployee> candidates) {}

    /**
     * Filas del calendario: quienes tienen la sucursal como base en algún día del mes y cualquiera que ya tenga
     * turnos en este calendario (una fila por persona). Candidatos: personal activo que rota entre sucursales
     * (franqueros, refuerzos, vendedores a prueba) sin fila todavía. Los encargados no tienen horario.
     */
    private Plan planEmployees(CurrentUser cu, Schedule s, List<Shift> live) {
        LocalDate first = s.period().atDay(1), last = s.period().atEndOfMonth();
        Long branchId = s.getBranch().getId();
        Map<Long, EmployeeProfile> byMembership = profiles.findByCompanyId(cu.companyId()).stream()
                .collect(Collectors.toMap(p -> p.getMembership().getId(), Function.identity()));
        Set<Long> base = assignments.findByBranchDuring(branchId, first, last).stream()
                .map(a -> a.getMembership().getId()).collect(Collectors.toSet());
        Map<Long, String> currentBranch = assignments.findCurrentByCompany(cu.companyId()).stream()
                .collect(Collectors.toMap(a -> a.getMembership().getId(), a -> a.getBranch().getName()));
        Set<Long> withShifts = live.stream().filter(x -> !x.isVacant())
                .map(x -> x.getMembership().getId()).collect(Collectors.toSet());

        List<PlanEmployee> rows = new ArrayList<>(), candidates = new ArrayList<>();
        for (var m : memberships.findByCompany(cu.companyId())) {
            EmployeeProfile p = byMembership.get(m.getId());
            com.shiftmanager.employee.StaffType type = p == null ? com.shiftmanager.employee.StaffType.REGULAR : p.getStaffType();
            boolean usable = m.isActive() && m.getUser().isActive();
            // los encargados no se planifican (solo aparecen si ya tenían turnos de antes, para poder quitarlos)
            boolean employee = m.getRole() == com.shiftmanager.employee.Role.EMPLOYEE;
            boolean row = withShifts.contains(m.getId()) || (usable && employee && base.contains(m.getId()));
            if (!row && !(usable && employee && type.rotates())) continue;
            String other = base.contains(m.getId()) ? null : currentBranch.get(m.getId());
            (row ? rows : candidates).add(new PlanEmployee(m.getId(), m.getUser().getFirstName(), m.getUser().getLastName(),
                    p == null ? null : p.getPosition(), p == null ? null : p.getWeeklyHours(), m.isActive(),
                    type == com.shiftmanager.employee.StaffType.FLOATER, other, type));
        }
        // primero el personal de la sucursal, después el que rota y el de otras sucursales
        Comparator<PlanEmployee> order = Comparator.comparing((PlanEmployee e) -> e.otherBranch() != null)
                .thenComparing(e -> e.staffType().rotates());
        rows.sort(order);
        candidates.sort(Comparator.comparing(PlanEmployee::staffType).thenComparing(PlanEmployee::firstName));
        return new Plan(rows, candidates);
    }

    /** Publica (o republica) el calendario: guarda una instantánea inmutable y notifica al plantel. */
    @Transactional
    public VersionSummary publish(CurrentUser cu, Long id, PublishRequest req) {
        Schedule s = support.schedule(cu, id);
        ZoneId zone = support.zone(cu.companyId());
        List<ShiftResponse> snapshot = shifts.findLiveBySchedule(s.getId()).stream()
                .map(x -> ShiftResponse.from(x, zone)).toList();
        boolean firstTime = s.neverPublished();
        // Vaciar uno ya publicado sí se puede publicar: es un cambio que el personal tiene que ver
        if (firstTime && snapshot.isEmpty()) throw new ConflictException("El horario todavía no tiene turnos: cargá al menos uno antes de publicarlo.");
        String content = json.writeValueAsString(snapshot);
        if (!firstTime) {
            // Volver a publicar lo mismo crearía una versión idéntica y avisaría a todos otra vez.
            versions.findFirstByScheduleIdOrderByVersionNumberDesc(s.getId())
                    .filter(last -> json.readTree(content).equals(json.readTree(last.getSnapshot()))) // JSONB reordena las claves
                    .ifPresent(last -> {
                        throw new ConflictException("No hay cambios desde la versión " + last.getVersionNumber()
                                + ": el horario publicado ya está al día.");
                    });
        }
        int number = s.publish(Instant.now());
        String summary = req == null || req.summary() == null || req.summary().isBlank() ? null : req.summary().trim();
        ScheduleVersion v = versions.save(new ScheduleVersion(s, number, content, summary, cu.userId()));

        audit.record(cu.companyId(), cu.userId(), "SCHEDULE_PUBLISHED", SchedulingSupport.AUDIT_ENTITY, s.getId(),
                Map.of("version", number, "shifts", snapshot.size()));

        String label = SchedulingSupport.monthLabel(s.period());
        // Se avisa al personal de la sucursal y a quien tenga turnos en este calendario (p. ej. franqueros).
        Set<Long> involved = new HashSet<>();
        assignments.findByBranchDuring(s.getBranch().getId(), s.period().atDay(1), s.period().atEndOfMonth())
                .forEach(a -> involved.add(a.getMembership().getId()));
        shifts.findLiveBySchedule(s.getId()).stream().filter(x -> !x.isVacant())
                .forEach(x -> involved.add(x.getMembership().getId()));
        List<Long> recipients = memberships.findByCompany(cu.companyId()).stream()
                .filter(m -> involved.contains(m.getId()) && m.isActive() && m.getUser().isActive())
                .map(m -> m.getUser().getId()).filter(uid -> !uid.equals(cu.userId())).toList();
        notifications.notify(cu.companyId(), recipients, NotificationType.SCHEDULE_PUBLISHED,
                (firstTime ? "Se publicó el horario de " + label : "Se actualizó el horario de " + label + " (versión " + number + ")")
                        + " · " + s.getBranch().getName(),
                summary, SchedulingSupport.AUDIT_ENTITY, s.getId());
        return toSummary(v, names(List.of(cu.userId())));
    }

    @Transactional(readOnly = true)
    public List<VersionSummary> versions(CurrentUser cu, Long id) {
        Schedule s = support.schedule(cu, id);
        var list = versions.findHeads(s.getId());
        Map<Long, String> names = names(list.stream().map(ScheduleVersionRepository.Head::publishedBy).toList());
        return list.stream().map(v -> new VersionSummary(v.versionNumber(), v.publishedAt(), names.get(v.publishedBy()), v.changeSummary())).toList();
    }

    @Transactional(readOnly = true)
    public VersionDetail version(CurrentUser cu, Long id, int number) {
        Schedule s = support.schedule(cu, id);
        ScheduleVersion v = versions.findByScheduleIdAndVersionNumber(s.getId(), number)
                .orElseThrow(() -> new NotFoundException("Versión no encontrada"));
        List<ShiftResponse> snapshot = json.readValue(v.getSnapshot(), new TypeReference<List<ShiftResponse>>() {});
        return new VersionDetail(toSummary(v, names(List.of(v.getPublishedBy()))), snapshot);
    }

    /** Registro de creación, publicaciones y cambios posteriores a la publicación. */
    @Transactional(readOnly = true)
    public List<AuditEntry> changes(CurrentUser cu, Long id) {
        Schedule s = support.schedule(cu, id);
        return audit.history(cu.companyId(), SchedulingSupport.AUDIT_ENTITY, s.getId());
    }

    /** Historial de una sucursal: sus altas, traslados y los cambios de todos sus calendarios. */
    @Transactional(readOnly = true)
    public List<BranchHistoryEntry> branchHistory(CurrentUser cu, Long branchId, int limit) {
        Branch b = branches.find(cu.companyId(), branchId);
        Map<Long, String> labels = schedules.findByBranch(cu.companyId(), b.getId()).stream()
                .collect(Collectors.toMap(Schedule::getId, s -> SchedulingSupport.monthLabel(s.period())));
        return audit.history(cu.companyId(), BranchService.ENTITY, b.getId(), SchedulingSupport.AUDIT_ENTITY, labels.keySet(), limit).stream()
                .map(e -> new BranchHistoryEntry(e.entry().at(), e.entry().action(), e.entry().actorName(), e.entry().details(),
                        e.childId(), e.childId() == null ? null : labels.get(e.childId()))).toList();
    }

    private Schedule visible(CurrentUser cu, Long id) {
        Schedule s = support.schedule(cu, id);
        if (!cu.isManager() && !s.isPublished()) throw new NotFoundException("Calendario no encontrado");
        return s;
    }

    private Map<Long, String> names(Collection<Long> userIds) {
        return users.findAllById(new HashSet<>(userIds)).stream()
                .collect(Collectors.toMap(User::getId, u -> u.getFirstName() + " " + u.getLastName()));
    }

    private static VersionSummary toSummary(ScheduleVersion v, Map<Long, String> names) {
        return new VersionSummary(v.getVersionNumber(), v.getPublishedAt(), names.get(v.getPublishedBy()), v.getChangeSummary());
    }
}
