package com.shiftmanager.scheduling;

import com.shiftmanager.branch.Branch;
import com.shiftmanager.branch.BranchAssignmentRepository;
import com.shiftmanager.branch.BranchRepository;
import com.shiftmanager.common.error.ForbiddenException;
import com.shiftmanager.common.error.InvalidRequestException;
import com.shiftmanager.common.security.CurrentUser;
import com.shiftmanager.employee.EmployeeProfile;
import com.shiftmanager.employee.EmployeeProfileRepository;
import com.shiftmanager.employee.Membership;
import com.shiftmanager.employee.MembershipRepository;
import com.shiftmanager.scheduling.SchedulingDtos.ShiftTypeResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

/**
 * RF-05: consulta de horarios. Cada persona ve sus turnos y los de sus compañeros en calendarios publicados,
 * con solo los datos laborales necesarios para organizar intercambios (nombre, sucursal, fecha y horario).
 * Los encargados ven también los borradores.
 */
@Service
public class CalendarService {
    static final int MAX_DAYS = 62;

    private final ShiftRepository shifts;
    private final ScheduleRepository schedules;
    private final MembershipRepository memberships;
    private final EmployeeProfileRepository profiles;
    private final BranchRepository branches;
    private final BranchAssignmentRepository assignments;
    private final ShiftTypeService shiftTypes;
    private final SchedulingSupport support;

    public CalendarService(ShiftRepository shifts, ScheduleRepository schedules, MembershipRepository memberships,
                           EmployeeProfileRepository profiles, BranchRepository branches,
                           BranchAssignmentRepository assignments, ShiftTypeService shiftTypes, SchedulingSupport support) {
        this.shifts = shifts;
        this.schedules = schedules;
        this.memberships = memberships;
        this.profiles = profiles;
        this.branches = branches;
        this.assignments = assignments;
        this.shiftTypes = shiftTypes;
        this.support = support;
    }

    public record CalendarShift(Long id, Long scheduleId, Long branchId, String branchName, Long membershipId,
                                String employeeName, LocalDate workDate, Long shiftTypeId, LocalTime startTime,
                                LocalTime endTime, boolean overnight, double hours, boolean dayOff, Shift.Status status,
                                String notes, boolean mine, boolean swappable, LocalTime breakStart, LocalTime breakEnd,
                                Instant modifiedAt) {}

    public record CalendarPerson(Long membershipId, String name, Long branchId, String branchName, boolean floater, boolean me,
                                 com.shiftmanager.employee.StaffType staffType) {}

    public record BranchOption(Long id, String name) {}

    public record CalendarView(LocalDate from, LocalDate to, String timeZone, List<CalendarPerson> people,
                               List<CalendarShift> shifts, List<ShiftTypeResponse> shiftTypes, List<BranchOption> branches,
                               Long branchId) {}

    /** Días con turno propio publicado más cercanos a una fecha: el próximo (desde ella) y el anterior. */
    public record MyShiftDates(LocalDate next, LocalDate previous) {}

    @Transactional(readOnly = true)
    public MyShiftDates around(CurrentUser cu, LocalDate date) {
        return new MyShiftDates(shifts.nextPublishedWorkDate(cu.membershipId(), date),
                shifts.lastPublishedWorkDate(cu.membershipId(), date));
    }

    @Transactional(readOnly = true)
    public CalendarView view(CurrentUser cu, LocalDate from, LocalDate to, Long branchId, Long membershipId, boolean mine,
                             boolean ownBranch) {
        if (to.isBefore(from)) throw new InvalidRequestException("El rango de fechas es inválido.");
        if (ChronoUnit.DAYS.between(from, to) >= MAX_DAYS) {
            throw new InvalidRequestException("Se pueden consultar como máximo " + MAX_DAYS + " días por vez.");
        }
        Long branch = branchId == null ? null : branches.findByIdAndCompanyId(branchId, cu.companyId())
                .orElseThrow(() -> new InvalidRequestException("Sucursal inexistente.")).getId();
        Long person = mine ? cu.membershipId() : membershipId;

        ZoneId zone = support.zone(cu.companyId());
        Instant now = Instant.now();
        LocalDate today = LocalDate.now(zone);
        Map<Long, Schedule> scheduleById = new HashMap<>();

        // Sucursal base al inicio del rango (un traslado programado no cambia la vista actual); si no hay, la vigente
        Map<Long, com.shiftmanager.branch.BranchAssignment> current = new HashMap<>();
        assignments.findCurrentByCompany(cu.companyId()).forEach(a -> current.put(a.getMembership().getId(), a));
        assignments.findByCompanyOn(cu.companyId(), from).forEach(a -> current.put(a.getMembership().getId(), a));

        List<Branch> active = branches.findByCompanyIdAndActiveTrueOrderByNameAsc(cu.companyId());
        java.util.function.Function<Shift, Long> branchOf = x -> scheduleById
                .computeIfAbsent(x.getScheduleId(), id -> schedules.findById(id).orElseThrow()).getBranch().getId();

        // Un empleado solo ve las planillas de su sucursal y de las sucursales donde tiene turnos en el período
        Set<Long> allowed = null;
        if (!cu.isManager()) {
            allowed = new HashSet<>();
            var own = current.get(cu.membershipId());
            if (own != null) allowed.add(own.getBranch().getId());
            for (Shift x : shifts.findForCalendar(cu.companyId(), from, to, true, null, cu.membershipId())) allowed.add(branchOf.apply(x));
            if (branch != null && !allowed.contains(branch) && !mine) {
                throw new ForbiddenException("Solo podés ver la planilla de tu sucursal o de una sucursal donde tengas turnos.");
            }
        }
        final Set<Long> visibleBranches = allowed;
        // «Compañeros» al abrir: la sucursal propia o, si no tiene, la primera que puede ver
        if (ownBranch && branch == null) {
            var own = current.get(cu.membershipId());
            List<Long> options = active.stream().map(Branch::getId).filter(id -> visibleBranches == null || visibleBranches.contains(id)).toList();
            branch = own != null && options.contains(own.getBranch().getId()) ? own.getBranch().getId() : options.isEmpty() ? null : options.getFirst();
        }
        final Long shown = branch;
        List<Shift> found = mine || shown != null || visibleBranches == null
                ? shifts.findForCalendar(cu.companyId(), from, to, !cu.isManager(), shown, person)
                : visibleBranches.stream().flatMap(b -> shifts.findForCalendar(cu.companyId(), from, to, true, b, person).stream())
                        .sorted(Comparator.comparing(Shift::getWorkDate).thenComparing(Shift::getStartsAt, Comparator.nullsLast(Comparator.naturalOrder())))
                        .toList();

        List<CalendarShift> list = found.stream()
                .filter(x -> !x.isVacant())
                .filter(x -> mine || visibleBranches == null || visibleBranches.contains(branchOf.apply(x)))
                .map(x -> { branchOf.apply(x); return toCalendar(x, scheduleById.get(x.getScheduleId()), cu, zone, now, today); })
                .toList();

        Map<Long, EmployeeProfile> profileBy = profiles.findByCompanyId(cu.companyId()).stream()
                .collect(Collectors.toMap(p -> p.getMembership().getId(), p -> p));
        Set<Long> withShifts = list.stream().map(CalendarShift::membershipId).collect(Collectors.toSet());
        List<CalendarPerson> people = new ArrayList<>();
        for (Membership m : memberships.findByCompany(cu.companyId())) {
            var a = current.get(m.getId());
            boolean inBranch = shown == null || (a != null && a.getBranch().getId().equals(shown));
            boolean self = m.getId().equals(cu.membershipId());
            // El encargado ve también al personal de la sucursal sin turnos; el empleado, solo a quien tiene turnos (y a sí mismo)
            boolean listed = cu.isManager()
                    ? m.isActive() && m.getUser().isActive() && m.getRole() == com.shiftmanager.employee.Role.EMPLOYEE && inBranch
                    : self && m.getRole() == com.shiftmanager.employee.Role.EMPLOYEE;
            boolean visible = withShifts.contains(m.getId()) || (listed && (person == null || m.getId().equals(person)));
            if (!visible) continue;
            EmployeeProfile p = profileBy.get(m.getId());
            people.add(new CalendarPerson(m.getId(), m.getUser().getFirstName() + " " + m.getUser().getLastName(),
                    a == null ? null : a.getBranch().getId(), a == null ? null : a.getBranch().getName(),
                    p != null && p.isFloater(), self,
                    p == null ? com.shiftmanager.employee.StaffType.REGULAR : p.getStaffType()));
        }
        // primero la propia persona
        people.sort(Comparator.comparing((CalendarPerson p) -> !p.me()));

        return new CalendarView(from, to, zone.getId(), people, list,
                shiftTypes.list(cu.companyId()).stream().map(ShiftTypeResponse::from).toList(),
                active.stream()
                        .filter(b -> visibleBranches == null || visibleBranches.contains(b.getId()))
                        .map(b -> new BranchOption(b.getId(), b.getName())).toList(), shown);
    }

    private static CalendarShift toCalendar(Shift s, Schedule sc, CurrentUser cu, ZoneId zone, Instant now, LocalDate today) {
        Membership m = s.getMembership();
        boolean mine = m.getId().equals(cu.membershipId());
        LocalTime start = null, end = null;
        boolean overnight = false;
        if (!s.isDayOff()) {
            ZonedDateTime zs = s.getStartsAt().atZone(zone), ze = s.getEndsAt().atZone(zone);
            start = zs.toLocalTime();
            end = ze.toLocalTime();
            overnight = ze.toLocalDate().isAfter(s.getWorkDate());
        }
        return new CalendarShift(s.getId(), sc.getId(), sc.getBranch().getId(), sc.getBranch().getName(), m.getId(),
                m.getUser().getFirstName() + " " + m.getUser().getLastName(), s.getWorkDate(),
                s.getShiftType() == null ? null : s.getShiftType().getId(), start, end, overnight,
                s.duration().toMinutes() / 60.0, s.isDayOff(), s.getStatus(),
                mine || cu.isManager() ? s.getNotes() : null, mine, swappable(s, sc, now, today),
                SplitTimes.local(s.getBreakStartsAt(), zone), SplitTimes.local(s.getBreakEndsAt(), zone), s.getModifiedAt());
    }

    /** Se puede ofrecer en un intercambio: publicado, sin cambios previos, futuro y de alguien activo. */
    public static boolean swappable(Shift s, Schedule sc, Instant now, LocalDate today) {
        if (!sc.isPublished() || s.getStatus() != Shift.Status.ACTIVE || s.isVacant() || !s.getMembership().isActive()) return false;
        return s.isDayOff() ? s.getWorkDate().isAfter(today) : s.getStartsAt().isAfter(now);
    }
}
