package com.shiftmanager.statistics;

import com.shiftmanager.audit.AuditService;
import com.shiftmanager.auth.User;
import com.shiftmanager.auth.UserRepository;
import com.shiftmanager.branch.Branch;
import com.shiftmanager.branch.BranchService;
import com.shiftmanager.common.error.ConflictException;
import com.shiftmanager.common.error.InvalidRequestException;
import com.shiftmanager.common.error.NotFoundException;
import com.shiftmanager.common.security.CurrentUser;
import com.shiftmanager.common.time.LocalRange;
import com.shiftmanager.employee.Membership;
import com.shiftmanager.employee.MembershipRepository;
import com.shiftmanager.scheduling.*;
import com.shiftmanager.statistics.WorkRecordDtos.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Horas trabajadas (RF-08) y su comparación con lo planificado. El encargado confirma los turnos publicados ya ocurridos
 * (con las horas programadas o corrigiéndolas) o carga horas sueltas; además llegan los fichajes que marca cada persona
 * ({@link ClockService}) y los importados de un archivo ({@link WorkRecordImportService}).
 */
@Service
public class WorkRecordService {
    static final String ENTITY = "WorkRecord";
    static final int MAX_DAYS = 62;
    /** Minutos de tolerancia para considerar una llegada tarde o una salida anticipada. */
    static final int TOLERANCE_MINUTES = 5;

    private final WorkRecordRepository repo;
    private final ShiftRepository shifts;
    private final ScheduleRepository schedules;
    private final MembershipRepository memberships;
    private final UserRepository users;
    private final BranchService branches;
    private final SchedulingSupport support;
    private final AuditService audit;

    public WorkRecordService(WorkRecordRepository repo, ShiftRepository shifts, ScheduleRepository schedules,
                             MembershipRepository memberships, UserRepository users, BranchService branches,
                             SchedulingSupport support, AuditService audit) {
        this.repo = repo;
        this.shifts = shifts;
        this.schedules = schedules;
        this.memberships = memberships;
        this.users = users;
        this.branches = branches;
        this.support = support;
        this.audit = audit;
    }

    // ------------------------------------------------------------------ planilla

    /** Turnos publicados ya ocurridos del rango con su registro, más las horas sueltas. */
    @Transactional(readOnly = true)
    public WorkSheet sheet(CurrentUser cu, LocalDate from, LocalDate to, Long branchId, Long membershipId) {
        if (from == null || to == null || to.isBefore(from)) throw new InvalidRequestException("Indicá un rango de fechas válido.");
        if (from.plusDays(MAX_DAYS).isBefore(to)) throw new InvalidRequestException("El rango no puede superar los " + MAX_DAYS + " días.");
        ZoneId zone = support.zone(cu.companyId());
        LocalDate today = LocalDate.now(zone);
        LocalDate until = to.isAfter(today) ? today : to;

        List<Shift> past = until.isBefore(from) ? List.of() : shifts.findForCalendar(cu.companyId(), from, until, true, branchId).stream()
                .filter(s -> !s.isDayOff() && (membershipId == null || s.getMembership().getId().equals(membershipId))).toList();
        Map<Long, Branch> branchOf = branchesOf(past);
        List<WorkRecord> records = repo.search(cu.companyId(), from, to, branchId, membershipId);
        Map<Long, String> names = names(records);
        Map<Long, WorkRecord> byShift = records.stream().filter(w -> w.getShift() != null)
                .collect(Collectors.toMap(w -> w.getShift().getId(), Function.identity()));

        List<SheetRow> rows = new ArrayList<>();
        for (Shift s : past) {
            Branch b = branchOf.get(s.getScheduleId());
            WorkRecord w = byShift.get(s.getId());
            LocalDateTime st = s.getStartsAt().atZone(zone).toLocalDateTime(), en = s.getEndsAt().atZone(zone).toLocalDateTime();
            rows.add(new SheetRow(s.getId(), s.getMembership().getId(), name(s.getMembership()), b.getId(), b.getName(),
                    s.getWorkDate(), st.toLocalTime(), en.toLocalTime(), en.toLocalDate().isAfter(s.getWorkDate()),
                    LocalRange.hours(s.getStartsAt(), s.getEndsAt()), w == null ? null : toResponse(w, zone, names), attendance(s, w)));
        }
        // Registros de turnos que hoy no figuran (otro filtro de sucursal, turno cambiado) se listan como sueltos
        Set<Long> listed = past.stream().map(Shift::getId).collect(Collectors.toSet());
        List<WorkRecordResponse> extra = records.stream().filter(w -> w.getShift() == null || !listed.contains(w.getShift().getId()))
                .map(w -> toResponse(w, zone, names)).toList();

        double scheduled = rows.stream().mapToDouble(SheetRow::scheduledHours).sum();
        double worked = records.stream().mapToDouble(WorkRecord::hours).sum();
        int recorded = (int) rows.stream().filter(r -> r.record() != null).count();
        int late = (int) rows.stream().filter(r -> r.attendance().lateMinutes() > TOLERANCE_MINUTES).count();
        int early = (int) rows.stream().filter(r -> r.attendance().earlyLeaveMinutes() > TOLERANCE_MINUTES).count();
        int open = (int) records.stream().filter(WorkRecord::isOpen).count();
        return new WorkSheet(from, to, rows, extra, new SheetTotals(round(scheduled), round(worked), rows.size(), recorded,
                rows.size() - recorded, late, early, open, TOLERANCE_MINUTES));
    }

    /** Llegada tarde y salida anticipada frente al turno; llegar antes o quedarse después no se marca (eso son horas extras). */
    static Attendance attendance(Shift s, WorkRecord w) {
        if (w == null) return new Attendance("NO_RECORD", 0, 0);
        int late = (int) Math.max(0, Duration.between(s.getStartsAt(), w.getStartsAt()).toMinutes());
        if (w.isOpen()) return new Attendance("OPEN", late, 0);
        int early = (int) Math.max(0, Duration.between(w.getEndsAt(), s.getEndsAt()).toMinutes());
        boolean irregular = late > TOLERANCE_MINUTES || early > TOLERANCE_MINUTES;
        return new Attendance(irregular ? "IRREGULAR" : "ON_TIME", late, early);
    }

    // ------------------------------------------------------------------ carga

    @Transactional
    public WorkRecordResponse create(CurrentUser cu, WorkRecordRequest req) {
        ZoneId zone = support.zone(cu.companyId());
        WorkRecord w = req.shiftId() != null ? fromShift(cu, req, zone) : loose(cu, req, zone);
        repo.save(w);
        audit.record(cu.companyId(), cu.userId(), "WORK_RECORDED", ENTITY, w.getId(), details(w, zone));
        return toResponse(w, zone, names(List.of(w)));
    }

    /** Marca turnos como trabajados según lo programado; omite los ya registrados o futuros. */
    @Transactional
    public ConfirmResult confirm(CurrentUser cu, ConfirmRequest req) {
        ZoneId zone = support.zone(cu.companyId());
        int created = 0, skipped = 0;
        for (Long id : new LinkedHashSet<>(req.shiftIds())) {
            WorkRecord w;
            try {
                w = fromShift(cu, new WorkRecordRequest(id, null, null, null, null, null, null), zone);
            } catch (ConflictException | InvalidRequestException e) { // ya registrado, futuro, franco o superpuesto
                skipped++;
                continue;
            }
            repo.save(w);
            audit.record(cu.companyId(), cu.userId(), "WORK_RECORDED", ENTITY, w.getId(), details(w, zone));
            created++;
        }
        return new ConfirmResult(created, skipped);
    }

    @Transactional
    public WorkRecordResponse update(CurrentUser cu, Long id, WorkRecordUpdate req) {
        WorkRecord w = find(cu, id);
        ZoneId zone = support.zone(cu.companyId());
        Map<String, Object> before = details(w, zone);
        LocalRange r = LocalRange.of(w.getWorkDate(), req.startTime(), req.endTime(), zone);
        if (repo.overlaps(w.getMembership().getId(), r.start(), r.end(), w.getId())) {
            throw new ConflictException(name(w.getMembership()) + " ya tiene horas registradas en esa franja.");
        }
        w.update(r.start(), r.end(), blankToNull(req.notes()), cu.userId());
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("before", before);
        d.put("after", details(w, zone));
        audit.record(cu.companyId(), cu.userId(), "WORK_RECORD_UPDATED", ENTITY, w.getId(), d);
        return toResponse(w, zone, names(List.of(w)));
    }

    /** Un registro es una declaración: se puede quitar si fue un error, y queda auditado. */
    @Transactional
    public void delete(CurrentUser cu, Long id) {
        WorkRecord w = find(cu, id);
        audit.record(cu.companyId(), cu.userId(), "WORK_RECORD_DELETED", ENTITY, w.getId(), details(w, support.zone(cu.companyId())));
        repo.delete(w);
    }

    // ------------------------------------------------------------------ reglas

    private WorkRecord fromShift(CurrentUser cu, WorkRecordRequest req, ZoneId zone) {
        Shift s = shifts.findInCompany(req.shiftId(), cu.companyId()).orElseThrow(() -> new NotFoundException("Turno no encontrado"));
        Schedule sc = schedules.findById(s.getScheduleId()).orElseThrow();
        if (s.isVacant() || s.isDayOff() || s.getStatus() == Shift.Status.CANCELLED || !sc.isPublished()) {
            throw new ConflictException("Solo se registran turnos de trabajo publicados y asignados.");
        }
        if (s.getWorkDate().isAfter(LocalDate.now(zone))) throw new InvalidRequestException("El turno todavía no ocurrió.");
        if (repo.existsByShiftId(s.getId())) throw new ConflictException("Ese turno ya tiene horas registradas.");
        Instant start = s.getStartsAt(), end = s.getEndsAt();
        if (req.startTime() != null || req.endTime() != null) {
            LocalRange r = LocalRange.of(s.getWorkDate(), req.startTime(), req.endTime(), zone);
            start = r.start();
            end = r.end();
        }
        Membership m = s.getMembership();
        if (repo.overlaps(m.getId(), start, end, null)) throw new ConflictException(name(m) + " ya tiene horas registradas en esa franja.");
        return new WorkRecord(m, sc.getBranch(), s, s.getWorkDate(), start, end, blankToNull(req.notes()), cu.userId());
    }

    private WorkRecord loose(CurrentUser cu, WorkRecordRequest req, ZoneId zone) {
        if (req.membershipId() == null || req.workDate() == null) throw new InvalidRequestException("Indicá el empleado y la fecha.");
        Membership m = memberships.findInCompany(req.membershipId(), cu.companyId())
                .orElseThrow(() -> new NotFoundException("Empleado no encontrado"));
        if (req.workDate().isAfter(LocalDate.now(zone))) throw new InvalidRequestException("No se registran horas de días futuros.");
        LocalRange r = LocalRange.of(req.workDate(), req.startTime(), req.endTime(), zone);
        if (repo.overlaps(m.getId(), r.start(), r.end(), null)) throw new ConflictException(name(m) + " ya tiene horas registradas en esa franja.");
        Branch b = req.branchId() != null ? branches.find(cu.companyId(), req.branchId()) : branches.branchOn(m.getId(), req.workDate());
        return new WorkRecord(m, b, null, req.workDate(), r.start(), r.end(), blankToNull(req.notes()), cu.userId());
    }

    // ------------------------------------------------------------------ apoyo

    WorkRecord find(CurrentUser cu, Long id) {
        return repo.findInCompany(id, cu.companyId()).orElseThrow(() -> new NotFoundException("Registro no encontrado"));
    }

    private Map<Long, Branch> branchesOf(List<Shift> list) {
        Set<Long> ids = list.stream().map(Shift::getScheduleId).collect(Collectors.toSet());
        Map<Long, Branch> out = new HashMap<>();
        schedules.findAllById(ids).forEach(sc -> out.put(sc.getId(), sc.getBranch()));
        return out;
    }

    Map<Long, String> names(Collection<WorkRecord> list) {
        Set<Long> ids = list.stream().map(WorkRecord::getRecordedBy).collect(Collectors.toSet());
        return users.findAllById(ids).stream().collect(Collectors.toMap(User::getId, u -> u.getFirstName() + " " + u.getLastName()));
    }

    static String name(Membership m) {
        return m.getUser().getFirstName() + " " + m.getUser().getLastName();
    }

    static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static double round(double v) {
        return Math.round(v * 10) / 10.0;
    }

    static Map<String, Object> details(WorkRecord w, ZoneId zone) {
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("employee", name(w.getMembership()));
        d.put("date", w.getWorkDate().toString());
        d.put("from", w.getStartsAt().atZone(zone).toLocalTime().toString());
        if (w.getEndsAt() != null) d.put("to", w.getEndsAt().atZone(zone).toLocalTime().toString());
        d.put("hours", w.hours());
        if (w.getSource() != WorkRecord.Source.MANUAL) d.put("source", w.getSource().name());
        if (w.getShift() != null) d.put("shiftId", w.getShift().getId());
        return d;
    }

    static WorkRecordResponse toResponse(WorkRecord w, ZoneId zone, Map<Long, String> names) {
        LocalDateTime st = w.getStartsAt().atZone(zone).toLocalDateTime();
        LocalDateTime en = w.isOpen() ? null : w.getEndsAt().atZone(zone).toLocalDateTime();
        return new WorkRecordResponse(w.getId(), w.getShift() == null ? null : w.getShift().getId(), w.getMembership().getId(),
                name(w.getMembership()), w.getBranch() == null ? null : w.getBranch().getId(),
                w.getBranch() == null ? null : w.getBranch().getName(), w.getWorkDate(), st.toLocalTime(),
                en == null ? null : en.toLocalTime(), en != null && en.toLocalDate().isAfter(w.getWorkDate()), w.hours(),
                w.getNotes(), names.get(w.getRecordedBy()), w.getCreatedAt(), w.getSource().name(), w.isOpen());
    }
}
