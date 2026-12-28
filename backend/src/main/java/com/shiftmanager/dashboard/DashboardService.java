package com.shiftmanager.dashboard;

import com.shiftmanager.absence.Absence;
import com.shiftmanager.absence.AbsenceRepository;
import com.shiftmanager.branch.Branch;
import com.shiftmanager.branch.BranchAssignment;
import com.shiftmanager.branch.BranchAssignmentRepository;
import com.shiftmanager.branch.BranchRepository;
import com.shiftmanager.common.error.NotFoundException;
import com.shiftmanager.common.security.CurrentUser;
import com.shiftmanager.employee.EmployeeProfile;
import com.shiftmanager.employee.EmployeeProfileRepository;
import com.shiftmanager.employee.JoinRequestRepository;
import com.shiftmanager.employee.Membership;
import com.shiftmanager.employee.MembershipRepository;
import com.shiftmanager.employee.StaffType;
import com.shiftmanager.overtime.OvertimeEntry;
import com.shiftmanager.overtime.OvertimeRepository;
import com.shiftmanager.overtime.OvertimeService;
import com.shiftmanager.scheduling.Schedule;
import com.shiftmanager.scheduling.ScheduleIssuesService;
import com.shiftmanager.scheduling.ScheduleRepository;
import com.shiftmanager.scheduling.SchedulingDtos.Issue;
import com.shiftmanager.scheduling.SchedulingSupport;
import com.shiftmanager.scheduling.Shift;
import com.shiftmanager.scheduling.ShiftRepository;
import com.shiftmanager.shiftswap.ShiftSwap;
import com.shiftmanager.shiftswap.ShiftSwapRepository;
import com.shiftmanager.vacation.VacationRequest;
import com.shiftmanager.vacation.VacationRequestRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.TextStyle;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Inicio del dueño y el encargado: un resumen de la empresa para la semana o el mes en curso, de todas las
 * sucursales o de una. Solo lee: arma las cifras con los mismos repositorios y reglas que el resto de la app
 * (alertas con {@link ScheduleIssuesService}, horas con {@link Shift#duration()}), sin cálculos propios de negocio.
 */
@Service
public class DashboardService {
    public enum Period { WEEK, MONTH }

    public record Range(Period period, LocalDate from, LocalDate to, LocalDate today) {}

    public record BranchRef(Long id, String name) {}

    /**
     * Cifras principales. {@code staffToPlan}: personal que necesita horario (empleados comunes activos de la
     * sucursal, más quien rota y ya tiene turnos); {@code staffWithPublished}: de ellos, con algún turno publicado
     * en el período; {@code staffWithDraftOnly}: con turnos solo en calendarios en borrador.
     */
    public record Kpis(int activeEmployees, int managers, int invited, int staffToPlan, int staffWithPublished,
                       int staffWithDraftOnly, double scheduledHours, double draftHours, int pendingTotal) {}

    public record Pending(int absences, int swaps, int vacations, int overtime, int invitations, int joinRequests) {}

    /** Estado del calendario de una sucursal en un mes del período ({@code status} nulo = no se creó). */
    public record MonthStatus(int year, int month, Long scheduleId, String status) {}

    public record BranchPlan(Long branchId, String name, int staff, int withPublished, int withDraftOnly,
                             double scheduledHours, List<MonthStatus> months) {}

    public record Person(Long membershipId, String name, String branchName, boolean draftOnly) {}

    /**
     * Evento o alerta del período, desde hoy. {@code kind}: un código de alerta de planificación
     * ({@code VACANT_SHIFT}, {@code WEEKLY_HOURS}, …) o {@code VACATION}, {@code ABSENCE}, {@code UNPUBLISHED}, {@code NO_SCHEDULE}, {@code PROFILE_INCOMPLETE} (sin fecha).
     */
    public record Event(String kind, String severity, LocalDate date, LocalDate endDate, String message,
                        Long branchId, String branchName, Long scheduleId) {}

    public record Dashboard(Range range, List<BranchRef> branches, Long branchId, Kpis kpis, Pending pending,
                            List<BranchPlan> planning, List<Person> unscheduled, List<Event> events) {}

    private static final Locale ES = Locale.forLanguageTag("es-AR");

    private final BranchRepository branches;
    private final BranchAssignmentRepository assignments;
    private final MembershipRepository memberships;
    private final EmployeeProfileRepository profiles;
    private final JoinRequestRepository joinRequests;
    private final ScheduleRepository schedules;
    private final ShiftRepository shifts;
    private final ScheduleIssuesService issues;
    private final ShiftSwapRepository swaps;
    private final VacationRequestRepository vacations;
    private final SchedulingSupport support;
    private final OvertimeRepository overtime;
    private final AbsenceRepository absences;

    public DashboardService(BranchRepository branches, BranchAssignmentRepository assignments, MembershipRepository memberships,
                            EmployeeProfileRepository profiles, JoinRequestRepository joinRequests, ScheduleRepository schedules,
                            ShiftRepository shifts, ScheduleIssuesService issues, ShiftSwapRepository swaps,
                            VacationRequestRepository vacations, SchedulingSupport support, OvertimeRepository overtime,
                            AbsenceRepository absences) {
        this.absences = absences;
        this.overtime = overtime;
        this.branches = branches;
        this.assignments = assignments;
        this.memberships = memberships;
        this.profiles = profiles;
        this.joinRequests = joinRequests;
        this.schedules = schedules;
        this.shifts = shifts;
        this.issues = issues;
        this.swaps = swaps;
        this.vacations = vacations;
        this.support = support;
    }

    @Transactional(readOnly = true)
    public Dashboard get(CurrentUser cu, Period period, Long branchId) {
        Long companyId = cu.companyId();
        LocalDate today = LocalDate.now(support.zone(companyId));
        LocalDate from = period == Period.WEEK ? today.with(DayOfWeek.MONDAY) : today.withDayOfMonth(1);
        LocalDate to = period == Period.WEEK ? from.plusDays(6) : YearMonth.from(today).atEndOfMonth();
        // Para saber de qué sucursal es cada persona: su asignación de hoy (o la del inicio, si el período no incluye hoy)
        LocalDate ref = today.isBefore(from) || today.isAfter(to) ? from : today;

        List<Branch> active = branches.findByCompanyIdAndActiveTrueOrderByNameAsc(companyId);
        if (branchId != null && active.stream().noneMatch(b -> b.getId().equals(branchId))) {
            throw new NotFoundException("Sucursal no encontrada.");
        }
        List<Branch> shown = active.stream().filter(b -> branchId == null || b.getId().equals(branchId)).toList();
        Set<Long> shownIds = shown.stream().map(Branch::getId).collect(Collectors.toSet());

        // Personas y su sucursal base
        Map<Long, Membership> people = memberships.findByCompany(companyId).stream()
                .filter(Membership::isActive).collect(Collectors.toMap(Membership::getId, Function.identity()));
        Map<Long, Branch> baseOf = new HashMap<>();
        for (BranchAssignment a : assignments.findByCompanyOn(companyId, ref)) baseOf.put(a.getMembership().getId(), a.getBranch());
        Map<Long, StaffType> typeOf = new HashMap<>();
        Set<Long> withoutHours = new HashSet<>();
        for (EmployeeProfile p : profiles.findByCompanyId(companyId)) {
            typeOf.put(p.getMembership().getId(), p.getStaffType());
            if (p.getWeeklyHours() == null) withoutHours.add(p.getMembership().getId());
        }
        List<Membership> employees = people.values().stream().filter(m -> !m.getRole().manages())
                .filter(m -> inShown(baseOf.get(m.getId()), shownIds, branchId)).toList();

        // Calendarios de los meses del período y sus turnos
        List<YearMonth> months = new ArrayList<>();
        for (YearMonth ym = YearMonth.from(from); !ym.isAfter(YearMonth.from(to)); ym = ym.plusMonths(1)) months.add(ym);
        Map<Long, Schedule> scheduleById = new HashMap<>();
        for (YearMonth ym : months) {
            schedules.findByCompanyAndPeriod(companyId, (short) ym.getYear(), (short) ym.getMonthValue())
                    .forEach(s -> scheduleById.put(s.getId(), s));
        }
        List<Shift> live = shifts.findForCalendar(companyId, from, to, false, null, null);

        Set<Long> withPublished = new HashSet<>();
        Set<Long> withDraft = new HashSet<>();
        Map<Long, Double> publishedHoursByBranch = new HashMap<>();
        double scheduledHours = 0, draftHours = 0;
        for (Shift s : live) {
            Schedule sc = scheduleById.get(s.getScheduleId());
            if (sc == null) continue;
            Long memberId = s.getMembership().getId();
            (sc.isPublished() ? withPublished : withDraft).add(memberId);
            if (s.isDayOff() || !shownIds.contains(sc.getBranch().getId())) continue;
            double h = s.duration().toMinutes() / 60.0;
            if (sc.isPublished()) {
                scheduledHours += h;
                publishedHoursByBranch.merge(sc.getBranch().getId(), h, Double::sum);
            } else {
                draftHours += h;
            }
        }

        // Quién necesita horario: los empleados comunes; los que rotan, solo si ya tienen turnos (como en la planilla)
        List<Membership> toPlan = employees.stream().filter(m -> {
            StaffType t = typeOf.get(m.getId());
            boolean rotates = t != null && t != StaffType.REGULAR;
            return !rotates || withPublished.contains(m.getId()) || withDraft.contains(m.getId());
        }).toList();
        int planned = (int) toPlan.stream().filter(m -> withPublished.contains(m.getId())).count();
        int draftOnly = (int) toPlan.stream().filter(m -> !withPublished.contains(m.getId()) && withDraft.contains(m.getId())).count();

        List<Person> unscheduled = toPlan.stream().filter(m -> !withPublished.contains(m.getId()))
                .map(m -> new Person(m.getId(), name(m), branchName(baseOf.get(m.getId())), withDraft.contains(m.getId())))
                .sorted(Comparator.comparing(Person::branchName, Comparator.nullsLast(Comparator.naturalOrder())).thenComparing(Person::name))
                .toList();

        // Pendientes
        Map<Long, Long> branchOfSchedule = new HashMap<>();
        schedules.findByCompany(companyId).forEach(s -> branchOfSchedule.put(s.getId(), s.getBranch().getId()));
        int pendingSwaps = (int) swaps.findByStatus(companyId, EnumSet.of(ShiftSwap.Status.PENDING_MANAGER)).stream()
                .filter(w -> branchId == null || branchId.equals(branchOfSchedule.get(w.getRequesterShift().getScheduleId()))
                        || branchId.equals(branchOfSchedule.get(w.getTargetShift().getScheduleId())))
                .count();
        int pendingVacations = vacations.search(companyId, VacationRequest.Status.PENDING, branchId).size();
        int pendingAbsences = absences.search(companyId, Absence.Status.REPORTED, branchId).size();
        // Solo las que puede resolver quien mira (un encargado no aprueba las propias)
        int pendingOvertime = (int) overtime.search(companyId, OvertimeEntry.Status.PENDING, null, branchId, null, null).stream()
                .filter(o -> OvertimeService.canReview(cu, o.getMembership().getId())).count();
        List<Membership> invitedAll = people.values().stream().filter(m -> !m.isAccepted()).toList();
        int invitations = (int) invitedAll.stream().filter(m -> inShown(baseOf.get(m.getId()), shownIds, branchId)).count();
        // Los pedidos para sumarse con el link no tienen sucursal: cuentan siempre
        int joins = joinRequests.findPending(companyId).size();
        Pending pending = new Pending(pendingAbsences, pendingSwaps, pendingVacations, pendingOvertime, invitations, joins);

        int activeCount = (int) employees.stream().filter(Membership::isAccepted).count();
        int managers = (int) people.values().stream().filter(m -> m.getRole().manages()).count();
        Kpis kpis = new Kpis(activeCount, managers, invitations, toPlan.size(), planned, draftOnly,
                round(scheduledHours), round(draftHours), pendingAbsences + pendingSwaps + pendingVacations + pendingOvertime + invitations + joins);

        // Planificación por sucursal
        List<BranchPlan> planning = new ArrayList<>();
        for (Branch b : shown) {
            List<Membership> staff = toPlan.stream().filter(m -> baseOf.get(m.getId()) != null && baseOf.get(m.getId()).getId().equals(b.getId())).toList();
            List<MonthStatus> ms = new ArrayList<>();
            for (YearMonth ym : months) {
                Schedule sc = scheduleById.values().stream()
                        .filter(s -> s.getBranch().getId().equals(b.getId()) && s.period().equals(ym))
                        .findFirst().orElse(null);
                ms.add(new MonthStatus(ym.getYear(), ym.getMonthValue(), sc == null ? null : sc.getId(), sc == null ? null : sc.getStatus().name()));
            }
            planning.add(new BranchPlan(b.getId(), b.getName(), staff.size(),
                    (int) staff.stream().filter(m -> withPublished.contains(m.getId())).count(),
                    (int) staff.stream().filter(m -> !withPublished.contains(m.getId()) && withDraft.contains(m.getId())).count(),
                    round(publishedHoursByBranch.getOrDefault(b.getId(), 0.0)), ms));
        }

        // Eventos y alertas: desde hoy hasta el fin del período
        List<Event> events = new ArrayList<>();
        LocalDate start = today.isAfter(from) ? today : from;
        if (!start.isAfter(to)) {
            List<Schedule> visible = scheduleById.values().stream().filter(sc -> shownIds.contains(sc.getBranch().getId())).toList();
            Map<Long, List<Issue>> found = issues.issues(visible, companyId);
            for (Schedule sc : visible) {
                Branch b = sc.getBranch();
                for (Issue i : found.get(sc.getId())) {
                    if (i.date() != null && (i.date().isBefore(start) || i.date().isAfter(to))) continue;
                    events.add(new Event(i.code(), i.severity().name(), i.date(), null, i.message(), b.getId(), b.getName(), sc.getId()));
                }
            }
            for (BranchPlan p : planning) {
                for (MonthStatus m : p.months()) {
                    YearMonth ym = YearMonth.of(m.year(), m.month());
                    if (ym.atEndOfMonth().isBefore(start)) continue;
                    LocalDate when = ym.atDay(1).isBefore(start) ? start : ym.atDay(1);
                    String monthName = ym.getMonth().getDisplayName(TextStyle.FULL, ES);
                    if (m.status() == null && p.staff() > 0) {
                        events.add(new Event("NO_SCHEDULE", "WARNING", when, null,
                                p.name() + " todavía no tiene calendario de " + monthName + ".", p.branchId(), p.name(), null));
                    } else if ("DRAFT".equals(m.status())) {
                        events.add(new Event("UNPUBLISHED", "WARNING", when, null,
                                "El calendario de " + monthName + " de " + p.name() + " está en borrador: los empleados no lo ven.",
                                p.branchId(), p.name(), m.scheduleId()));
                    }
                }
            }
            for (VacationRequest v : vacations.search(companyId, VacationRequest.Status.APPROVED, branchId)) {
                if (v.getEndsOn().isBefore(start) || v.getStartsOn().isAfter(to)) continue;
                Branch b = v.getBranch();
                events.add(new Event("VACATION", "INFO", v.getStartsOn().isBefore(start) ? start : v.getStartsOn(), v.getEndsOn(),
                        name(v.getMembership()) + " está de vacaciones", b.getId(), b.getName(), null));
            }
        }
        if (!start.isAfter(to)) {
            for (Absence a : absences.search(companyId, Absence.Status.CONFIRMED, branchId)) {
                if (a.getEndsOn().isBefore(start) || a.getStartsOn().isAfter(to)) continue;
                Branch b = a.getBranch();
                events.add(new Event("ABSENCE", "INFO", a.getStartsOn().isBefore(start) ? start : a.getStartsOn(), a.getEndsOn(),
                        name(a.getMembership()) + " está ausente", b == null ? null : b.getId(), branchName(b), null));
            }
        }
        // Fichas sin horas semanales pactadas: sin ellas no se puede avisar de horas de más
        for (Membership m : employees) {
            if (!withoutHours.contains(m.getId()) && typeOf.containsKey(m.getId())) continue;
            Branch b = baseOf.get(m.getId());
            events.add(new Event("PROFILE_INCOMPLETE", "INFO", null, null, "A " + name(m) + " le faltan las horas semanales pactadas.",
                    b == null ? null : b.getId(), branchName(b), null));
        }
        events.sort(Comparator.comparing(Event::date, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(e -> severityRank(e.severity())));

        return new Dashboard(new Range(period, from, to, today), active.stream().map(b -> new BranchRef(b.getId(), b.getName())).toList(),
                branchId, kpis, pending, planning, unscheduled, events);
    }

    /** Con todas las sucursales cuenta también a quien no tiene sucursal asignada. */
    private static boolean inShown(Branch b, Set<Long> shownIds, Long branchId) {
        return b == null ? branchId == null : shownIds.contains(b.getId());
    }

    private static String name(Membership m) {
        return m.getUser().getFirstName() + " " + m.getUser().getLastName();
    }

    private static String branchName(Branch b) {
        return b == null ? null : b.getName();
    }

    private static int severityRank(String s) {
        return switch (s) { case "ERROR" -> 0; case "WARNING" -> 1; default -> 2; };
    }

    private static double round(double h) {
        return Math.round(h * 10) / 10.0;
    }
}
