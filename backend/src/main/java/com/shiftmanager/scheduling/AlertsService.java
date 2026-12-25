package com.shiftmanager.scheduling;

import com.shiftmanager.branch.Branch;
import com.shiftmanager.branch.BranchRepository;
import com.shiftmanager.common.security.CurrentUser;
import com.shiftmanager.scheduling.SchedulingDtos.Issue;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.YearMonth;
import java.util.*;

/**
 * Página «Alertas»: las alertas de planificación de un mes, por sucursal. Usa las mismas reglas que el editor
 * ({@link ScheduleIssuesService}); una sucursal sin calendario ese mes aparece sin alertas y con {@code scheduleId} nulo.
 */
@Service
public class AlertsService {
    public record BranchAlerts(Long branchId, String branchName, Long scheduleId, String status, int version, List<Issue> issues) {}

    public record MonthAlerts(int year, int month, List<BranchAlerts> branches) {}

    private final BranchRepository branches;
    private final ScheduleRepository schedules;
    private final ScheduleIssuesService issues;

    public AlertsService(BranchRepository branches, ScheduleRepository schedules, ScheduleIssuesService issues) {
        this.branches = branches;
        this.schedules = schedules;
        this.issues = issues;
    }

    @Transactional(readOnly = true)
    public MonthAlerts month(CurrentUser cu, YearMonth period) {
        Map<Long, Schedule> byBranch = new HashMap<>();
        schedules.findByCompanyAndPeriod(cu.companyId(), (short) period.getYear(), (short) period.getMonthValue())
                .forEach(s -> byBranch.put(s.getBranch().getId(), s));
        List<Branch> active = branches.findByCompanyIdAndActiveTrueOrderByNameAsc(cu.companyId());
        Map<Long, List<Issue>> found = issues.issues(
                active.stream().map(b -> byBranch.get(b.getId())).filter(Objects::nonNull).toList(), cu.companyId());
        List<BranchAlerts> out = new ArrayList<>();
        for (Branch b : active) {
            Schedule s = byBranch.get(b.getId());
            if (s == null) {
                out.add(new BranchAlerts(b.getId(), b.getName(), null, null, 0, List.of()));
                continue;
            }
            List<Issue> list = new ArrayList<>(found.get(s.getId()));
            list.sort(Comparator.comparing(Issue::date, Comparator.nullsLast(Comparator.naturalOrder())));
            out.add(new BranchAlerts(b.getId(), b.getName(), s.getId(), s.getStatus().name(), s.getCurrentVersion(), list));
        }
        return new MonthAlerts(period.getYear(), period.getMonthValue(), out);
    }
}
