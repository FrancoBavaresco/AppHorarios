package com.shiftmanager.statistics;

import com.shiftmanager.branch.Branch;
import com.shiftmanager.branch.BranchAssignmentRepository;
import com.shiftmanager.branch.BranchService;
import com.shiftmanager.common.error.NotFoundException;
import com.shiftmanager.common.security.CurrentUser;
import com.shiftmanager.common.time.LocalRange;
import com.shiftmanager.employee.*;
import com.shiftmanager.overtime.OvertimeEntry;
import com.shiftmanager.overtime.OvertimeRepository;
import com.shiftmanager.scheduling.ScheduleRepository;
import com.shiftmanager.scheduling.SchedulingSupport;
import com.shiftmanager.scheduling.Shift;
import com.shiftmanager.scheduling.ShiftRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.TextStyle;
import java.util.*;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * RF-08. Horas programadas = turnos de calendarios publicados; trabajadas = registros manuales; extras = aprobadas.
 * La diferencia compara lo registrado con lo programado hasta hoy (lo futuro todavía no se puede haber trabajado).
 */
@Service
public class StatisticsService {
    static final int TREND_MONTHS = 6;
    private static final Locale ES = Locale.of("es");

    private final ShiftRepository shifts;
    private final ScheduleRepository schedules;
    private final WorkRecordRepository records;
    private final OvertimeRepository overtime;
    private final MembershipRepository memberships;
    private final EmployeeProfileRepository profiles;
    private final BranchAssignmentRepository assignments;
    private final BranchService branches;
    private final SchedulingSupport support;

    public StatisticsService(ShiftRepository shifts, ScheduleRepository schedules, WorkRecordRepository records,
                             OvertimeRepository overtime, MembershipRepository memberships, EmployeeProfileRepository profiles,
                             BranchAssignmentRepository assignments, BranchService branches, SchedulingSupport support) {
        this.shifts = shifts;
        this.schedules = schedules;
        this.records = records;
        this.overtime = overtime;
        this.memberships = memberships;
        this.profiles = profiles;
        this.assignments = assignments;
        this.branches = branches;
        this.support = support;
    }

    public record Summary(double scheduledHours, double scheduledHoursToDate, double workedHours, double overtimeHours,
                          double differenceHours, int shifts, int scheduledDays, int workedDays, int daysOff,
                          int unrecordedShifts) {}

    public record DayRow(LocalDate date, String branchName, String label, boolean dayOff, double scheduledHours,
                         double workedHours, double overtimeHours) {}

    public record MonthPoint(int year, int month, String label, double scheduledHours, double workedHours, double overtimeHours) {}

    public record IndividualStats(Long membershipId, String name, String branchName, boolean floater, int year, int month,
                                  String periodLabel, LocalDate today, Double expectedHours, double pendingOvertimeHours,
                                  Summary summary, List<DayRow> days, List<MonthPoint> trend) {}

    public record EmployeeRow(Long membershipId, String name, String branchName, boolean floater, boolean active,
                              Double expectedHours, Summary summary) {}

    public record TypeRow(String name, String color, int shifts, double hours) {}

    public record BranchRow(Long branchId, String name, double scheduledHours, double workedHours, double overtimeHours,
                            int shifts, int daysOff) {}

    public record CompanyStats(int year, int month, String periodLabel, Long branchId, String branchName, LocalDate today,
                               Summary totals, int employeeCount, long pendingOvertime, List<EmployeeRow> employees,
                               List<TypeRow> types, List<BranchRow> branches, List<MonthPoint> trend) {}

    /** Datos de un período: turnos publicados (con su sucursal), registros y horas extras aprobadas. */
    private record Data(List<Shift> shifts, Map<Long, Branch> branchOfSchedule, List<WorkRecord> records, List<OvertimeEntry> overtime) {
        Data filter(Predicate<Long> member, LocalDate from, LocalDate to) {
            return new Data(
                    shifts.stream().filter(s -> member.test(s.getMembership().getId()) && in(s.getWorkDate(), from, to)).toList(),
                    branchOfSchedule,
                    records.stream().filter(w -> member.test(w.getMembership().getId()) && in(w.getWorkDate(), from, to)).toList(),
                    overtime.stream().filter(o -> member.test(o.getMembership().getId()) && in(o.getWorkDate(), from, to)).toList());
        }

        Branch branchOf(Shift s) { return branchOfSchedule.get(s.getScheduleId()); }

        private static boolean in(LocalDate d, LocalDate from, LocalDate to) { return !d.isBefore(from) && !d.isAfter(to); }
    }

    // ------------------------------------------------------------------ individuales

    @Transactional(readOnly = true)
    public IndividualStats individual(CurrentUser cu, Long membershipId, YearMonth period) {
        Membership m = memberships.findInCompany(membershipId, cu.companyId())
                .orElseThrow(() -> new NotFoundException("Empleado no encontrado"));
        ZoneId zone = support.zone(cu.companyId());
        LocalDate today = LocalDate.now(zone);
        LocalDate from = period.atDay(1), to = period.atEndOfMonth();
        YearMonth first = period.minusMonths(TREND_MONTHS - 1);
        Data all = load(cu.companyId(), first.atDay(1), to, null).filter(id -> id.equals(membershipId), first.atDay(1), to);
        Data month = all.filter(id -> true, from, to);

        List<DayRow> days = new ArrayList<>();
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
            LocalDate day = d;
            List<Shift> onDay = month.shifts().stream().filter(s -> s.getWorkDate().equals(day)).toList();
            List<WorkRecord> rec = month.records().stream().filter(w -> w.getWorkDate().equals(day)).toList();
            List<OvertimeEntry> ot = month.overtime().stream().filter(o -> o.getWorkDate().equals(day)).toList();
            if (onDay.isEmpty() && rec.isEmpty() && ot.isEmpty()) continue;
            boolean dayOff = !onDay.isEmpty() && onDay.stream().allMatch(Shift::isDayOff);
            String label = onDay.isEmpty() ? "Sin turno" : onDay.stream()
                    .map(s -> s.isDayOff() ? "Franco" : hm(s.getStartsAt(), zone) + "–" + hm(s.getEndsAt(), zone))
                    .collect(Collectors.joining(" / "));
            String branch = onDay.stream().map(month::branchOf).filter(Objects::nonNull).map(Branch::getName).findFirst()
                    .orElse(rec.stream().map(WorkRecord::getBranch).filter(Objects::nonNull).map(Branch::getName).findFirst().orElse(null));
            days.add(new DayRow(day, branch, label, dayOff,
                    round(onDay.stream().filter(s -> !s.isDayOff()).mapToDouble(StatisticsService::hours).sum()),
                    round(rec.stream().mapToDouble(WorkRecord::hours).sum()),
                    round(ot.stream().mapToDouble(OvertimeEntry::hours).sum())));
        }

        double pending = overtime.findInPeriod(cu.companyId(), from, to, List.of(OvertimeEntry.Status.PENDING)).stream()
                .filter(o -> o.getMembership().getId().equals(membershipId)).mapToDouble(OvertimeEntry::hours).sum();
        EmployeeProfile profile = profiles.findByMembershipId(membershipId).orElse(null);
        LocalDate ref = today.isBefore(from) ? from : today.isAfter(to) ? to : today;
        Branch base = branches.branchOn(membershipId, ref);
        String branchName = base == null ? null : base.getName();
        return new IndividualStats(m.getId(), name(m), branchName, profile != null && profile.isFloater(),
                period.getYear(), period.getMonthValue(), label(period), today, expected(profile, period), round(pending),
                summarize(month, today), days, trend(all, first, period));
    }

    // ------------------------------------------------------------------ generales

    @Transactional(readOnly = true)
    public CompanyStats company(CurrentUser cu, YearMonth period, Long branchId) {
        Branch branch = branchId == null ? null : branches.find(cu.companyId(), branchId);
        ZoneId zone = support.zone(cu.companyId());
        LocalDate today = LocalDate.now(zone);
        LocalDate from = period.atDay(1), to = period.atEndOfMonth();
        YearMonth first = period.minusMonths(TREND_MONTHS - 1);
        Data all = load(cu.companyId(), first.atDay(1), to, branchId);
        Data month = all.filter(id -> true, from, to);

        // Sucursal de cada persona en el período (al último día ya ocurrido del mes); si no hay, la vigente
        LocalDate ref = today.isBefore(from) ? from : today.isAfter(to) ? to : today;
        Map<Long, Branch> current = new HashMap<>();
        assignments.findCurrentByCompany(cu.companyId()).forEach(a -> current.put(a.getMembership().getId(), a.getBranch()));
        assignments.findByCompanyOn(cu.companyId(), ref).forEach(a -> current.put(a.getMembership().getId(), a.getBranch()));
        Map<Long, EmployeeProfile> profileOf = profiles.findByCompanyId(cu.companyId()).stream()
                .collect(Collectors.toMap(p -> p.getMembership().getId(), p -> p, (a, b) -> a));
        Set<Long> withData = new HashSet<>();
        month.shifts().forEach(s -> withData.add(s.getMembership().getId()));
        month.records().forEach(w -> withData.add(w.getMembership().getId()));
        month.overtime().forEach(o -> withData.add(o.getMembership().getId()));

        List<EmployeeRow> rows = new ArrayList<>();
        for (Membership m : memberships.findByCompany(cu.companyId())) {
            Branch b = current.get(m.getId());
            boolean staff = m.isActive() && m.getRole() == Role.EMPLOYEE && (branchId == null || (b != null && b.getId().equals(branchId)));
            if (!withData.contains(m.getId()) && !staff) continue;
            EmployeeProfile p = profileOf.get(m.getId());
            rows.add(new EmployeeRow(m.getId(), name(m), b == null ? null : b.getName(), p != null && p.isFloater(), m.isActive(),
                    expected(p, period), summarize(month.filter(id -> id.equals(m.getId()), from, to), today)));
        }

        List<TypeRow> types = new ArrayList<>();
        Map<String, List<Shift>> byType = new LinkedHashMap<>();
        month.shifts().stream().filter(s -> !s.isDayOff()).sorted(Comparator.comparing(Shift::getStartsAt))
                .forEach(s -> byType.computeIfAbsent(s.getShiftType() == null ? "" : s.getShiftType().getName() + "\u0000" + s.getShiftType().getColor(),
                        k -> new ArrayList<>()).add(s));
        byType.forEach((k, list) -> {
            String[] parts = k.split("\u0000");
            types.add(new TypeRow(k.isEmpty() ? "Personalizado" : parts[0], k.isEmpty() ? "#64748b" : parts[1], list.size(),
                    round(list.stream().mapToDouble(StatisticsService::hours).sum())));
        });
        types.sort(Comparator.comparingInt(TypeRow::shifts).reversed());

        List<BranchRow> branchRows = new ArrayList<>();
        if (branchId == null) {
            Map<Long, Branch> seen = new LinkedHashMap<>();
            month.shifts().forEach(s -> Optional.ofNullable(month.branchOf(s)).ifPresent(b -> seen.putIfAbsent(b.getId(), b)));
            month.records().forEach(w -> Optional.ofNullable(w.getBranch()).ifPresent(b -> seen.putIfAbsent(b.getId(), b)));
            month.overtime().forEach(o -> Optional.ofNullable(o.getBranch()).ifPresent(b -> seen.putIfAbsent(b.getId(), b)));
            for (Branch b : seen.values()) {
                List<Shift> sh = month.shifts().stream().filter(s -> month.branchOf(s) != null && month.branchOf(s).getId().equals(b.getId())).toList();
                branchRows.add(new BranchRow(b.getId(), b.getName(),
                        round(sh.stream().filter(s -> !s.isDayOff()).mapToDouble(StatisticsService::hours).sum()),
                        round(month.records().stream().filter(w -> w.getBranch() != null && w.getBranch().getId().equals(b.getId())).mapToDouble(WorkRecord::hours).sum()),
                        round(month.overtime().stream().filter(o -> o.getBranch() != null && o.getBranch().getId().equals(b.getId())).mapToDouble(OvertimeEntry::hours).sum()),
                        (int) sh.stream().filter(s -> !s.isDayOff()).count(), (int) sh.stream().filter(Shift::isDayOff).count()));
            }
            branchRows.sort(Comparator.comparing(BranchRow::name));
        }

        return new CompanyStats(period.getYear(), period.getMonthValue(), label(period), branchId,
                branch == null ? null : branch.getName(), today, summarize(month, today),
                (int) rows.stream().filter(r -> r.summary().shifts() > 0 || r.summary().workedHours() > 0 || r.summary().overtimeHours() > 0).count(),
                overtime.countByCompanyIdAndStatus(cu.companyId(), OvertimeEntry.Status.PENDING),
                rows, types, branchRows, trend(all, first, period));
    }

    // ------------------------------------------------------------------ cálculo

    private Data load(Long companyId, LocalDate from, LocalDate to, Long branchId) {
        List<Shift> sh = shifts.findForCalendar(companyId, from, to, true, branchId);
        Map<Long, Branch> branchOf = new HashMap<>();
        schedules.findAllById(sh.stream().map(Shift::getScheduleId).collect(Collectors.toSet()))
                .forEach(sc -> branchOf.put(sc.getId(), sc.getBranch()));
        List<WorkRecord> rec = records.search(companyId, from, to, branchId, null);
        List<OvertimeEntry> ot = overtime.findInPeriod(companyId, from, to, List.of(OvertimeEntry.Status.APPROVED)).stream()
                .filter(o -> branchId == null || (o.getBranch() != null && o.getBranch().getId().equals(branchId))).toList();
        return new Data(sh, branchOf, rec, ot);
    }

    static Summary summarize(Data d, LocalDate today) {
        List<Shift> work = d.shifts().stream().filter(s -> !s.isDayOff()).toList();
        List<Shift> pastWork = work.stream().filter(s -> !s.getWorkDate().isAfter(today)).toList();
        double scheduled = work.stream().mapToDouble(StatisticsService::hours).sum();
        double toDate = pastWork.stream().mapToDouble(StatisticsService::hours).sum();
        double worked = d.records().stream().mapToDouble(WorkRecord::hours).sum();
        Set<Long> recorded = d.records().stream().filter(w -> w.getShift() != null).map(w -> w.getShift().getId()).collect(Collectors.toSet());
        return new Summary(round(scheduled), round(toDate), round(worked),
                round(d.overtime().stream().mapToDouble(OvertimeEntry::hours).sum()), round(worked - toDate), work.size(),
                (int) work.stream().map(Shift::getWorkDate).distinct().count(),
                (int) d.records().stream().map(WorkRecord::getWorkDate).distinct().count(),
                (int) d.shifts().stream().filter(Shift::isDayOff).count(),
                (int) pastWork.stream().filter(s -> !recorded.contains(s.getId())).count());
    }

    private static List<MonthPoint> trend(Data d, YearMonth first, YearMonth last) {
        List<MonthPoint> out = new ArrayList<>();
        for (YearMonth p = first; !p.isAfter(last); p = p.plusMonths(1)) {
            Data m = d.filter(id -> true, p.atDay(1), p.atEndOfMonth());
            out.add(new MonthPoint(p.getYear(), p.getMonthValue(),
                    p.getMonth().getDisplayName(TextStyle.SHORT, ES).replace(".", "") + " " + String.valueOf(p.getYear()).substring(2),
                    round(m.shifts().stream().filter(s -> !s.isDayOff()).mapToDouble(StatisticsService::hours).sum()),
                    round(m.records().stream().mapToDouble(WorkRecord::hours).sum()),
                    round(m.overtime().stream().mapToDouble(OvertimeEntry::hours).sum())));
        }
        return out;
    }

    private static Double expected(EmployeeProfile p, YearMonth period) {
        if (p == null || p.getWeeklyHours() == null) return null;
        return p.getWeeklyHours().multiply(BigDecimal.valueOf(period.lengthOfMonth() / 7.0)).setScale(1, RoundingMode.HALF_UP).doubleValue();
    }

    private static double hours(Shift s) {
        return LocalRange.hours(s.getStartsAt(), s.getEndsAt());
    }

    private static String hm(java.time.Instant i, ZoneId zone) {
        return i.atZone(zone).toLocalTime().toString();
    }

    static String name(Membership m) {
        return m.getUser().getFirstName() + " " + m.getUser().getLastName();
    }

    static String label(YearMonth p) {
        String m = p.getMonth().getDisplayName(TextStyle.FULL, ES);
        return Character.toUpperCase(m.charAt(0)) + m.substring(1) + " " + p.getYear();
    }

    private static double round(double v) {
        return Math.round(v * 10) / 10.0;
    }
}
