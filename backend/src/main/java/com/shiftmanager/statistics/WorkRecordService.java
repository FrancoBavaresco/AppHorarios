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
    private final com.shiftmanager.absence.AbsenceRepository absences;

    public WorkRecordService(WorkRecordRepository repo, ShiftRepository shifts, ScheduleRepository schedules,
                             MembershipRepository memberships, UserRepository users, BranchService branches,
                             SchedulingSupport support, AuditService audit,
                             com.shiftmanager.absence.AbsenceRepository absences) {
        this.absences = absences;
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
        Instant now = Instant.now();

        List<Shift> past = until.isBefore(from) ? List.of() : shifts.findForCalendar(cu.companyId(), from, until, true, branchId, membershipId).stream()
                .filter(s -> !s.isDayOff() && !s.getStartsAt().isAfter(now)).toList();
        Map<Long, Branch> branchOf = branchesOf(past);
        List<WorkRecord> records = repo.search(cu.companyId(), from, to, branchId, membershipId);
        Map<Long, String> names = names(records);
        // Un registro por tramo: el horario cortado puede tener dos
        Map<Long, WorkRecord[]> byShift = new HashMap<>();
        records.stream().filter(w -> w.getShift() != null)
                .forEach(w -> byShift.computeIfAbsent(w.getShift().getId(), k -> new WorkRecord[2])[w.getSegment() == 2 ? 1 : 0] = w);
        Set<Long> absent = absentShifts(past, from, until);
        List<SheetRow> rows = new ArrayList<>();
        for (Shift s : past) {
            Branch b = branchOf.get(s.getScheduleId());
            WorkRecord[] ws = byShift.getOrDefault(s.getId(), new WorkRecord[2]);
            LocalDateTime st = s.getStartsAt().atZone(zone).toLocalDateTime(), en = s.getEndsAt().atZone(zone).toLocalDateTime();
            WorkRecord first = ws[0] != null ? ws[0] : ws[1], second = ws[0] != null ? ws[1] : null;
            rows.add(new SheetRow(s.getId(), s.getMembership().getId(), name(s.getMembership()), b.getId(), b.getName(),
                    s.getWorkDate(), st.toLocalTime(), en.toLocalTime(), en.toLocalDate().isAfter(s.getWorkDate()),
                    Math.round(s.duration().toMinutes() / 6.0) / 10.0, first == null ? null : toResponse(first, zone, names),
                    first == null && absent.contains(s.getId()) ? new Attendance("ABSENT", 0, 0) : attendance(s, ws[0], ws[1], now),
                    SplitTimes.local(s.getBreakStartsAt(), zone), SplitTimes.local(s.getBreakEndsAt(), zone),
                    second == null ? null : toResponse(second, zone, names)));
        }
        // Registros de turnos que hoy no figuran (otro filtro de sucursal, turno cambiado) se listan como sueltos
        Set<Long> listed = past.stream().map(Shift::getId).collect(Collectors.toSet());
        List<WorkRecordResponse> extra = records.stream().filter(w -> w.getShift() == null || !listed.contains(w.getShift().getId()))
                .map(w -> toResponse(w, zone, names)).toList();

        double scheduled = rows.stream().mapToDouble(SheetRow::scheduledHours).sum();
        double worked = records.stream().mapToDouble(WorkRecord::hours).sum();
        int recorded = (int) rows.stream().filter(r -> r.record() != null).count();
        int missed = (int) rows.stream().filter(r -> r.attendance().status().equals("ABSENT")).count();
        int late = (int) rows.stream().filter(r -> r.attendance().lateMinutes() > TOLERANCE_MINUTES).count();
        int early = (int) rows.stream().filter(r -> r.attendance().earlyLeaveMinutes() > TOLERANCE_MINUTES).count();
        int open = (int) records.stream().filter(WorkRecord::isOpen).count();
        return new WorkSheet(from, to, rows, extra, new SheetTotals(round(scheduled), round(worked), rows.size(), recorded,
                rows.size() - recorded - missed, missed, late, early, open, TOLERANCE_MINUTES));
    }

    /** Turnos que caen en una falta o licencia confirmada de su persona: no se trabajaron, no están «sin registrar». */
    private Set<Long> absentShifts(List<Shift> list, LocalDate from, LocalDate to) {
        if (list.isEmpty()) return Set.of();
        var found = absences.findConfirmed(list.stream().map(s -> s.getMembership().getId()).collect(Collectors.toSet()), from, to);
        return list.stream().filter(s -> found.stream().anyMatch(a ->
                a.getMembership().getId().equals(s.getMembership().getId()) && a.covers(s.getWorkDate()))).map(Shift::getId).collect(Collectors.toSet());
    }

    /** Llegada tarde y salida anticipada frente al turno; llegar antes o quedarse después no se marca (eso son horas extras). */
    static Attendance attendance(Shift s, WorkRecord w) {
        return attendance(s, w, null, Instant.now());
    }

    /**
     * Por tramo: tarde = entrada después del inicio del tramo; antes = salida previa a su fin. En un horario cortado,
     * un tramo ya terminado sin registro cuenta entero (el primero como llegada tarde, el segundo como salida anticipada).
     */
    static Attendance attendance(Shift s, WorkRecord w1, WorkRecord w2, Instant now) {
        if (w1 == null && w2 == null) return new Attendance("NO_RECORD", 0, 0);
        WorkRecord[] ws = {w1, w2};
        int late = 0, early = 0;
        boolean open = false;
        for (int seg = 1; seg <= s.segments(); seg++) {
            WorkRecord w = ws[seg - 1];
            Instant a = s.segmentStart(seg), b = s.segmentEnd(seg);
            if (w == null) {
                if (!b.isAfter(now)) {
                    int missing = (int) Duration.between(a, b).toMinutes();
                    if (seg == 1) late += missing; else early += missing;
                }
                continue;
            }
            late += (int) Math.max(0, Duration.between(a, w.getStartsAt()).toMinutes());
            if (w.isOpen()) { open = true; continue; }
            early += (int) Math.max(0, Duration.between(w.getEndsAt(), b).toMinutes());
        }
        if (open) return new Attendance("OPEN", late, early);
        boolean irregular = late > TOLERANCE_MINUTES || early > TOLERANCE_MINUTES;
        return new Attendance(irregular ? "IRREGULAR" : "ON_TIME", late, early);
    }

    // ------------------------------------------------------------------ carga

    @Transactional
    public WorkRecordResponse create(CurrentUser cu, WorkRecordRequest req) {
        ZoneId zone = support.zone(cu.companyId());
        List<WorkRecord> list = req.shiftId() != null ? fromShift(cu, req, zone) : List.of(loose(cu, req, zone));
        for (WorkRecord w : list) {
            repo.save(w);
            audit.record(cu.companyId(), cu.userId(), "WORK_RECORDED", ENTITY, w.getId(), details(w, zone));
        }
        WorkRecord w = list.getFirst();
        return toResponse(w, zone, names(List.of(w)));
    }

    /** Marca turnos como trabajados según lo programado; omite los ya registrados o futuros. */
    @Transactional
    public ConfirmResult confirm(CurrentUser cu, ConfirmRequest req) {
        ZoneId zone = support.zone(cu.companyId());
        int created = 0, skipped = 0;
        for (Long id : new LinkedHashSet<>(req.shiftIds())) {
            List<WorkRecord> list;
            try {
                list = fromShift(cu, new WorkRecordRequest(id, null, null, null, null, null, null), zone);
            } catch (ConflictException | InvalidRequestException e) { // ya registrado, futuro, franco o superpuesto
                skipped++;
                continue;
            }
            for (WorkRecord w : list) {
                repo.save(w);
                audit.record(cu.companyId(), cu.userId(), "WORK_RECORDED", ENTITY, w.getId(), details(w, zone));
            }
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
        memberships.lock(w.getMembership().getId());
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

    /**
     * Registro desde un turno. Sin horas propias se registra lo programado (en un horario cortado, un registro por
     * tramo). Con horas propias se registra un solo tramo: el que más se superpone y todavía no tiene registro.
     */
    private List<WorkRecord> fromShift(CurrentUser cu, WorkRecordRequest req, ZoneId zone) {
        Shift s = shifts.findInCompany(req.shiftId(), cu.companyId()).orElseThrow(() -> new NotFoundException("Turno no encontrado"));
        Schedule sc = schedules.findById(s.getScheduleId()).orElseThrow();
        if (s.isVacant() || s.isDayOff() || s.getStatus() == Shift.Status.CANCELLED || !sc.isPublished()) {
            throw new ConflictException("Solo se registran turnos de trabajo publicados y asignados.");
        }
        if (s.getStartsAt().isAfter(Instant.now())) throw new InvalidRequestException("El turno todavía no empezó.");
        Membership m = s.getMembership();
        memberships.lock(m.getId());
        List<WorkRecord> out = new ArrayList<>();
        if (req.startTime() == null && req.endTime() == null) {
            if (!absentShifts(List.of(s), s.getWorkDate(), s.getWorkDate()).isEmpty()) {
                throw new ConflictException(name(m) + " figura ausente ese día. Si trabajó una parte, cargá el horario que hizo.");
            }
            if (repo.existsByShiftId(s.getId())) throw new ConflictException("Ese turno ya tiene horas registradas.");
            for (int seg = 1; seg <= s.segments(); seg++) {
                Instant start = s.segmentStart(seg), end = s.segmentEnd(seg);
                if (repo.overlaps(m.getId(), start, end, null)) throw new ConflictException(name(m) + " ya tiene horas registradas en esa franja.");
                out.add(new WorkRecord(m, sc.getBranch(), s, seg, s.getWorkDate(), start, end, blankToNull(req.notes()), cu.userId(), WorkRecord.Source.MANUAL));
            }
            return out;
        }
        LocalRange r = LocalRange.of(s.getWorkDate(), req.startTime(), req.endTime(), zone);
        int seg = segmentFor(s, r.start(), r.end(), x -> repo.existsByShiftIdAndSegment(s.getId(), x));
        if (seg == 0) throw new ConflictException("Ese turno ya tiene horas registradas.");
        if (repo.overlaps(m.getId(), r.start(), r.end(), null)) throw new ConflictException(name(m) + " ya tiene horas registradas en esa franja.");
        out.add(new WorkRecord(m, sc.getBranch(), s, seg, s.getWorkDate(), r.start(), r.end(), blankToNull(req.notes()), cu.userId(), WorkRecord.Source.MANUAL));
        return out;
    }

    /** Tramo libre que más se superpone con [start, end) (o el primero libre); 0 si no queda ninguno. */
    static int segmentFor(Shift s, Instant start, Instant end, java.util.function.IntPredicate taken) {
        int best = 0;
        long bestOverlap = -1;
        for (int seg = 1; seg <= s.segments(); seg++) {
            if (taken.test(seg)) continue;
            Instant a = s.segmentStart(seg).isAfter(start) ? s.segmentStart(seg) : start;
            Instant b = s.segmentEnd(seg).isBefore(end) ? s.segmentEnd(seg) : end;
            long overlap = Math.max(0, Duration.between(a, b).toMinutes());
            if (overlap > bestOverlap) { best = seg; bestOverlap = overlap; }
        }
        return best;
    }

    private WorkRecord loose(CurrentUser cu, WorkRecordRequest req, ZoneId zone) {
        if (req.membershipId() == null || req.workDate() == null) throw new InvalidRequestException("Indicá el empleado y la fecha.");
        Membership m = memberships.findInCompany(req.membershipId(), cu.companyId())
                .orElseThrow(() -> new NotFoundException("Empleado no encontrado"));
        if (req.workDate().isAfter(LocalDate.now(zone))) throw new InvalidRequestException("No se registran horas de días futuros.");
        LocalRange r = LocalRange.of(req.workDate(), req.startTime(), req.endTime(), zone);
        if (r.start().isAfter(Instant.now())) throw new InvalidRequestException("No se registran horas que todavía no pasaron.");
        memberships.lock(m.getId());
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
                w.getNotes(), names.get(w.getRecordedBy()), w.getCreatedAt(), w.getSource().name(), w.isOpen(), w.getSegment());
    }
}
