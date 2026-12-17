package com.shiftmanager.scheduling;

import com.shiftmanager.common.security.CurrentUser;
import com.shiftmanager.scheduling.SchedulingDtos.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.*;

/**
 * Estadísticas de planificación de un calendario (sucursal + mes): horas programadas, turnos, francos,
 * vacantes y cobertura. Las horas trabajadas y extras llegan en la Fase 5.
 */
@Service
public class ScheduleStatsService {
    private final ScheduleService schedules;

    public ScheduleStatsService(ScheduleService schedules) {
        this.schedules = schedules;
    }

    public record EmployeeStats(Long membershipId, String name, boolean floater, String otherBranch, double hours,
                                int shifts, int dayOffs, int nightShifts, int weekendShifts, Double expectedHours) {}

    public record DayStats(LocalDate date, int people, double hours, int vacant) {}

    public record TypeStats(Long shiftTypeId, String name, String color, int shifts, double hours) {}

    public record Totals(double hours, int shifts, int dayOffs, int nightShifts, int vacantShifts, double vacantHours,
                         int uncoveredDays, int employees) {}

    public record ScheduleStats(ScheduleSummary schedule, Totals totals, List<EmployeeStats> employees,
                                List<DayStats> days, List<TypeStats> types) {}

    @Transactional(readOnly = true)
    public ScheduleStats stats(CurrentUser cu, Long scheduleId) {
        ScheduleDetail d = schedules.detail(cu, scheduleId);
        var period = java.time.YearMonth.of(d.schedule().year(), d.schedule().month());
        double weeksInMonth = period.lengthOfMonth() / 7.0;

        Map<Long, List<ShiftResponse>> byEmployee = new HashMap<>();
        d.shifts().stream().filter(s -> s.membershipId() != null)
                .forEach(s -> byEmployee.computeIfAbsent(s.membershipId(), k -> new ArrayList<>()).add(s));

        List<EmployeeStats> employees = new ArrayList<>();
        for (PlanEmployee e : d.employees()) {
            List<ShiftResponse> list = byEmployee.getOrDefault(e.membershipId(), List.of());
            List<ShiftResponse> work = list.stream().filter(s -> !s.dayOff()).toList();
            Double expected = e.weeklyHours() == null ? null
                    : e.weeklyHours().multiply(BigDecimal.valueOf(weeksInMonth)).setScale(1, RoundingMode.HALF_UP).doubleValue();
            employees.add(new EmployeeStats(e.membershipId(), e.firstName() + " " + e.lastName(), e.floater(), e.otherBranch(),
                    round(work.stream().mapToDouble(ShiftResponse::hours).sum()), work.size(),
                    (int) list.stream().filter(ShiftResponse::dayOff).count(),
                    (int) work.stream().filter(ShiftResponse::overnight).count(),
                    (int) work.stream().filter(s -> isWeekend(s.workDate())).count(), expected));
        }
        employees.sort(Comparator.comparingDouble(EmployeeStats::hours).reversed());

        List<DayStats> days = new ArrayList<>();
        int uncovered = 0;
        for (LocalDate day = period.atDay(1); !day.isAfter(period.atEndOfMonth()); day = day.plusDays(1)) {
            LocalDate dd = day;
            List<ShiftResponse> onDay = d.shifts().stream().filter(s -> s.workDate().equals(dd) && !s.dayOff()).toList();
            int people = (int) onDay.stream().filter(s -> s.membershipId() != null).map(ShiftResponse::membershipId).distinct().count();
            int vacant = (int) onDay.stream().filter(s -> s.membershipId() == null).count();
            if (people == 0) uncovered++;
            days.add(new DayStats(dd, people, round(onDay.stream().filter(s -> s.membershipId() != null)
                    .mapToDouble(ShiftResponse::hours).sum()), vacant));
        }

        List<TypeStats> types = new ArrayList<>();
        for (ShiftTypeResponse t : d.shiftTypes()) {
            List<ShiftResponse> ofType = d.shifts().stream().filter(s -> t.id().equals(s.shiftTypeId()) && s.membershipId() != null).toList();
            if (!ofType.isEmpty()) {
                types.add(new TypeStats(t.id(), t.name(), t.color(), ofType.size(),
                        round(ofType.stream().mapToDouble(ShiftResponse::hours).sum())));
            }
        }
        List<ShiftResponse> custom = d.shifts().stream().filter(s -> s.shiftTypeId() == null && s.membershipId() != null && !s.dayOff()).toList();
        if (!custom.isEmpty()) {
            types.add(new TypeStats(null, "Personalizado", "#64748b", custom.size(),
                    round(custom.stream().mapToDouble(ShiftResponse::hours).sum())));
        }

        List<ShiftResponse> assignedWork = d.shifts().stream().filter(s -> s.membershipId() != null && !s.dayOff()).toList();
        List<ShiftResponse> vacants = d.shifts().stream().filter(s -> s.membershipId() == null).toList();
        Totals totals = new Totals(round(assignedWork.stream().mapToDouble(ShiftResponse::hours).sum()), assignedWork.size(),
                (int) d.shifts().stream().filter(ShiftResponse::dayOff).count(),
                (int) assignedWork.stream().filter(ShiftResponse::overnight).count(),
                vacants.size(), round(vacants.stream().mapToDouble(ShiftResponse::hours).sum()), uncovered,
                (int) employees.stream().filter(e -> e.shifts() > 0 || e.dayOffs() > 0).count());
        return new ScheduleStats(d.schedule(), totals, employees, days, types);
    }

    private static boolean isWeekend(LocalDate d) {
        return d.getDayOfWeek() == DayOfWeek.SATURDAY || d.getDayOfWeek() == DayOfWeek.SUNDAY;
    }

    private static double round(double v) {
        return Math.round(v * 10) / 10.0;
    }
}
