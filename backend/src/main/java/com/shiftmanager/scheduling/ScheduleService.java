package com.shiftmanager.scheduling;

import com.shiftmanager.audit.AuditService;
import com.shiftmanager.audit.AuditService.AuditEntry;
import com.shiftmanager.auth.User;
import com.shiftmanager.auth.UserRepository;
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

    public ScheduleService(ScheduleRepository schedules, ScheduleVersionRepository versions, ShiftRepository shifts,
                           ShiftService shiftService, ShiftTypeService shiftTypes, MembershipRepository memberships,
                           UserRepository users, EmployeeProfileRepository profiles, SchedulingSupport support, AuditService audit,
                           NotificationService notifications, JsonMapper json) {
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
    }

    @Transactional(readOnly = true)
    public List<ScheduleSummary> list(CurrentUser cu) {
        return schedules.findByCompanyIdOrderByYearDescMonthDesc(cu.companyId()).stream()
                .filter(s -> cu.isManager() || s.isPublished()) // los empleados solo ven lo publicado
                .map(ScheduleSummary::from).toList();
    }

    @Transactional
    public CreateScheduleResponse create(CurrentUser cu, CreateScheduleRequest req) {
        YearMonth period = YearMonth.of(req.year(), req.month());
        if (schedules.findByCompanyIdAndYearAndMonth(cu.companyId(), (short) req.year().intValue(),
                (short) req.month().intValue()).isPresent()) {
            throw new ConflictException("Ya existe el calendario de " + SchedulingSupport.monthLabel(period) + ".");
        }
        Schedule s = schedules.save(new Schedule(cu.companyId(), period, cu.userId()));
        audit.record(cu.companyId(), cu.userId(), "SCHEDULE_CREATED", SchedulingSupport.AUDIT_ENTITY, s.getId(),
                Map.of("period", period.toString(), "copyPreviousMonth", req.copyPreviousMonth()));

        CopyResult copied = null;
        if (req.copyPreviousMonth()) {
            YearMonth prev = period.minusMonths(1);
            copied = schedules.findByCompanyIdAndYearAndMonth(cu.companyId(), (short) prev.getYear(), (short) prev.getMonthValue())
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

        Map<Long, EmployeeProfile> byMembership = profiles.findByCompanyId(cu.companyId()).stream()
                .collect(Collectors.toMap(p -> p.getMembership().getId(), Function.identity()));
        Set<Long> withShifts = live.stream().map(x -> x.getMembership().getId()).collect(Collectors.toSet());
        List<PlanEmployee> employees = memberships.findByCompany(cu.companyId()).stream()
                .filter(m -> (m.isActive() && m.getUser().isActive()) || withShifts.contains(m.getId()))
                .map(m -> {
                    EmployeeProfile p = byMembership.get(m.getId());
                    return new PlanEmployee(m.getId(), m.getUser().getFirstName(), m.getUser().getLastName(),
                            p == null ? null : p.getPosition(), p == null ? null : p.getWeeklyHours(), m.isActive());
                }).toList();

        return new ScheduleDetail(ScheduleSummary.from(s), zone.getId(),
                live.stream().map(x -> ShiftResponse.from(x, zone)).toList(), employees,
                shiftTypes.list(cu.companyId()).stream().map(ShiftTypeResponse::from).toList());
    }

    /** Publica (o republica) el calendario: guarda una instantánea inmutable y notifica al plantel. */
    @Transactional
    public VersionSummary publish(CurrentUser cu, Long id, PublishRequest req) {
        Schedule s = support.schedule(cu, id);
        ZoneId zone = support.zone(cu.companyId());
        List<ShiftResponse> snapshot = shifts.findLiveBySchedule(s.getId()).stream()
                .map(x -> ShiftResponse.from(x, zone)).toList();
        boolean firstTime = s.neverPublished();
        int number = s.publish(Instant.now());
        String summary = req == null || req.summary() == null || req.summary().isBlank() ? null : req.summary().trim();
        ScheduleVersion v = versions.save(new ScheduleVersion(s, number, json.writeValueAsString(snapshot), summary, cu.userId()));

        audit.record(cu.companyId(), cu.userId(), "SCHEDULE_PUBLISHED", SchedulingSupport.AUDIT_ENTITY, s.getId(),
                Map.of("version", number, "shifts", snapshot.size()));

        String label = SchedulingSupport.monthLabel(s.period());
        List<Long> recipients = memberships.findByCompany(cu.companyId()).stream()
                .filter(m -> m.isActive() && m.getUser().isActive())
                .map(m -> m.getUser().getId()).filter(uid -> !uid.equals(cu.userId())).toList();
        notifications.notify(cu.companyId(), recipients, NotificationType.SCHEDULE_PUBLISHED,
                firstTime ? "Se publicó el horario de " + label : "Se actualizó el horario de " + label + " (versión " + number + ")",
                summary, SchedulingSupport.AUDIT_ENTITY, s.getId());
        return toSummary(v, names(List.of(cu.userId())));
    }

    @Transactional(readOnly = true)
    public List<VersionSummary> versions(CurrentUser cu, Long id) {
        Schedule s = support.schedule(cu, id);
        List<ScheduleVersion> list = versions.findByScheduleIdOrderByVersionNumberDesc(s.getId());
        Map<Long, String> names = names(list.stream().map(ScheduleVersion::getPublishedBy).toList());
        return list.stream().map(v -> toSummary(v, names)).toList();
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
