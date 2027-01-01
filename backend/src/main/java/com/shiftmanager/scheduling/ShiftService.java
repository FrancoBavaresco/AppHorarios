package com.shiftmanager.scheduling;

import com.shiftmanager.audit.AuditService;
import com.shiftmanager.branch.BranchService;
import com.shiftmanager.common.error.ConflictException;
import com.shiftmanager.common.error.InvalidRequestException;
import com.shiftmanager.common.error.NotFoundException;
import com.shiftmanager.common.security.CurrentUser;
import com.shiftmanager.employee.Membership;
import com.shiftmanager.employee.MembershipRepository;
import com.shiftmanager.employee.Role;
import com.shiftmanager.notification.NotificationService;
import com.shiftmanager.notification.NotificationType;
import com.shiftmanager.scheduling.SchedulingDtos.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;

/**
 * RF-03: asignación, modificación, eliminación y copia de turnos.
 * Antes de la primera publicación los cambios son libres; después quedan auditados, el turno pasa a
 * MODIFIED y se notifica a los empleados afectados (RF-04).
 */
@Service
public class ShiftService {
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM");
    private static final int MAX_REASONS = 20;

    private final ShiftRepository shifts;
    private final MembershipRepository memberships;
    private final ShiftTypeService shiftTypes;
    private final SchedulingSupport support;
    private final AuditService audit;
    private final NotificationService notifications;
    private final BranchService branches;
    private final org.springframework.context.ApplicationEventPublisher events;

    private final com.shiftmanager.vacation.VacationRequestRepository vacations;
    private final com.shiftmanager.absence.AbsenceRepository absences;
    private final com.shiftmanager.overtime.OvertimeRepository overtime;
    private final com.shiftmanager.statistics.WorkRecordRepository workRecords;

    public ShiftService(ShiftRepository shifts, MembershipRepository memberships, ShiftTypeService shiftTypes,
                        SchedulingSupport support, AuditService audit, NotificationService notifications,
                        BranchService branches, org.springframework.context.ApplicationEventPublisher events,
                        com.shiftmanager.vacation.VacationRequestRepository vacations,
                        com.shiftmanager.absence.AbsenceRepository absences,
                        com.shiftmanager.overtime.OvertimeRepository overtime,
                        com.shiftmanager.statistics.WorkRecordRepository workRecords) {
        this.workRecords = workRecords;
        this.overtime = overtime;
        this.absences = absences;
        this.vacations = vacations;
        this.shifts = shifts;
        this.memberships = memberships;
        this.shiftTypes = shiftTypes;
        this.support = support;
        this.audit = audit;
        this.notifications = notifications;
        this.branches = branches;
        this.events = events;
    }

    // ------------------------------------------------------------------ alta / modificación / baja

    @Transactional
    public ShiftResponse create(CurrentUser cu, Long scheduleId, ShiftRequest req) {
        Schedule s = support.schedule(cu, scheduleId);
        ZoneId zone = support.zone(cu.companyId());
        Change c = createShift(cu, s, zone, req);
        notify(cu, s, c);
        return ShiftResponse.from(c.shift(), zone);
    }

    @Transactional
    public ShiftResponse update(CurrentUser cu, Long scheduleId, Long shiftId, ShiftRequest req) {
        Schedule s = support.schedule(cu, scheduleId);
        ZoneId zone = support.zone(cu.companyId());
        Change c = updateShift(cu, s, zone, shiftId, req);
        notify(cu, s, c);
        return ShiftResponse.from(c.shift(), zone);
    }

    @Transactional
    public void delete(CurrentUser cu, Long scheduleId, Long shiftId) {
        Schedule s = support.schedule(cu, scheduleId);
        ZoneId zone = support.zone(cu.companyId());
        notify(cu, s, removeShift(cu, s, zone, shiftId));
    }

    /**
     * Varios cambios de una vez (pegar en la grilla, asignar una plantilla a varias celdas, borrar una selección).
     * Cada cambio se valida con las mismas reglas; los que no se pueden aplicar se informan y el resto se guarda.
     * Con el calendario publicado se audita cada cambio y cada persona recibe una sola notificación.
     */
    @Transactional
    public BatchResult batch(CurrentUser cu, Long scheduleId, BatchRequest req) {
        Schedule s = support.schedule(cu, scheduleId);
        ZoneId zone = support.zone(cu.companyId());
        int applied = 0, skipped = 0;
        List<String> reasons = new ArrayList<>();
        Map<Long, Membership> affected = new LinkedHashMap<>();
        for (BatchItem it : req.items()) {
            try {
                Change c;
                if (it.delete()) {
                    if (it.shiftId() == null) throw new InvalidRequestException("Falta indicar el turno a quitar.");
                    c = removeShift(cu, s, zone, it.shiftId());
                } else if (it.shift() == null) {
                    throw new InvalidRequestException("Faltan los datos del turno.");
                } else {
                    c = it.shiftId() == null ? createShift(cu, s, zone, it.shift()) : updateShift(cu, s, zone, it.shiftId(), it.shift());
                }
                applied++;
                c.notices().forEach(n -> affected.put(n.to().getId(), n.to()));
            } catch (ConflictException | InvalidRequestException | NotFoundException e) {
                skipped++;
                if (reasons.size() < MAX_REASONS) reasons.add(label(cu, it) + ": " + e.getMessage());
            }
        }
        if (s.isPublished() && !affected.isEmpty()) {
            notifyChange(cu, s, affected.values(), "Se actualizó tu horario",
                    "Revisá el horario de " + SchedulingSupport.monthLabel(s.period()) + ".");
        }
        return new BatchResult(applied, skipped, reasons);
    }

    private record Notice(Membership to, String title, String body) {}

    /** Cambio aplicado y, si el calendario está publicado, qué se le avisa a cada persona (solo lo suyo: las notas son privadas). */
    private record Change(Shift shift, List<Notice> notices) {
        static Change of(Shift shift, Membership to, String title, String body) {
            return new Change(shift, to == null ? List.of() : List.of(new Notice(to, title, body)));
        }
    }

    private void notify(CurrentUser cu, Schedule s, Change c) {
        c.notices().forEach(n -> notifyChange(cu, s, List.of(n.to()), n.title(), n.body()));
    }

    private String label(CurrentUser cu, BatchItem it) {
        if (it.shift() == null) return "Turno";
        String who = "Vacante";
        if (it.shift().membershipId() != null) {
            who = memberships.findInCompany(it.shift().membershipId(), cu.companyId())
                    .map(m -> m.getUser().getFirstName() + " " + m.getUser().getLastName()).orElse("Empleado");
        }
        return who + " (" + it.shift().workDate().format(DAY) + ")";
    }

    private Change createShift(CurrentUser cu, Schedule s, ZoneId zone, ShiftRequest req) {
        Membership m = req.membershipId() == null ? null : member(cu, req.membershipId());
        Shift shift = new Shift(s, m, cu.userId());
        apply(cu, s, shift, req, zone);
        shifts.save(shift);
        if (!s.isPublished()) return new Change(shift, List.of());
        String desc = describe(shift, zone);
        audit.record(cu.companyId(), cu.userId(), "SHIFT_CREATED", SchedulingSupport.AUDIT_ENTITY, s.getId(),
                Map.of("shiftId", shift.getId(), "after", desc));
        return Change.of(shift, m, "Se agregó un turno a tu horario", desc);
    }

    private Change updateShift(CurrentUser cu, Schedule s, ZoneId zone, Long shiftId, ShiftRequest req) {
        Shift shift = live(s, shiftId);
        Membership before = shift.getMembership();
        String beforeDesc = describe(shift, zone);

        apply(cu, s, shift, req, zone);

        String afterDesc = describe(shift, zone);
        if (!s.isPublished() || beforeDesc.equals(afterDesc)) return new Change(shift, List.of());
        shift.markModified();
        events.publishEvent(new ShiftChangedEvent(cu.companyId(), shift.getId(), "el turno fue modificado por un encargado"));
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("shiftId", shift.getId());
        details.put("before", beforeDesc);
        details.put("after", afterDesc);
        audit.record(cu.companyId(), cu.userId(), "SHIFT_UPDATED", SchedulingSupport.AUDIT_ENTITY, s.getId(), details);
        Membership after = shift.getMembership();
        if (Objects.equals(before, after)) return Change.of(shift, after, "Se modificó tu turno", beforeDesc + " → " + afterDesc);
        // Cambió de persona: cada una se entera de lo suyo, sin los datos del turno de la otra
        List<Notice> notices = new ArrayList<>(2);
        if (before != null) notices.add(new Notice(before, "Se quitó un turno de tu horario", beforeDesc));
        if (after != null) notices.add(new Notice(after, "Se agregó un turno a tu horario", afterDesc));
        return new Change(shift, notices);
    }

    private Change removeShift(CurrentUser cu, Schedule s, ZoneId zone, Long shiftId) {
        Shift shift = live(s, shiftId);
        if (s.neverPublished()) {
            shifts.delete(shift);
            return new Change(shift, List.of());
        }
        // Publicado: se conserva el registro para el historial.
        String desc = describe(shift, zone);
        shift.cancel(cu.userId());
        events.publishEvent(new ShiftChangedEvent(cu.companyId(), shift.getId(), "el turno fue quitado del horario"));
        // Persona y día, para marcar en la planilla dónde estaba el turno borrado
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("shiftId", shift.getId());
        details.put("before", desc);
        details.put("membershipId", shift.getMembership() == null ? null : shift.getMembership().getId());
        details.put("date", shift.getWorkDate().toString());
        audit.record(cu.companyId(), cu.userId(), "SHIFT_DELETED", SchedulingSupport.AUDIT_ENTITY, s.getId(), details);
        return Change.of(shift, shift.getMembership(), "Se quitó un turno de tu horario", desc);
    }

    /**
     * Baja de una persona: sus turnos que todavía no empezaron quedan vacantes (para cubrirlos) y sus francos se
     * quitan. En lo publicado queda auditado, como cualquier cambio.
     */
    @org.springframework.context.event.EventListener
    public void onEmployeeDeactivated(com.shiftmanager.employee.EmployeeDeactivated e) {
        LocalDate today = LocalDate.now(support.zone(e.by().companyId()));
        vacate(e.by(), e.membershipId(), today, today.plusYears(10), "uno de los empleados fue dado de baja");
    }

    /** Un empleado pasa a encargado: los encargados no tienen horario, así que lo que no empezó queda para cubrir. */
    @org.springframework.context.event.EventListener
    public void onEmployeePromoted(com.shiftmanager.employee.EmployeePromoted e) {
        LocalDate today = LocalDate.now(support.zone(e.by().companyId()));
        vacate(e.by(), e.membershipId(), today, today.plusYears(10), "uno de los empleados pasó a ser encargado");
    }

    /** Vacaciones aprobadas: los turnos de esos días quedan vacantes, con las mismas reglas que la baja. */
    @org.springframework.context.event.EventListener
    public void onVacationShiftsFreed(com.shiftmanager.vacation.VacationShiftsFreed e) {
        vacate(e.by(), e.membershipId(), e.from(), e.to(), "uno de los empleados va a estar de vacaciones");
    }

    /** Falta o licencia confirmada: los turnos que no empezaron quedan vacantes. El motivo no se cuenta a los demás. */
    @org.springframework.context.event.EventListener
    public void onAbsenceShiftsFreed(com.shiftmanager.absence.AbsenceShiftsFreed e) {
        vacate(e.by(), e.membershipId(), e.from(), e.to(), "uno de los empleados no va a estar ese día");
    }

    private void vacate(CurrentUser cu, Long membershipId, LocalDate from, LocalDate to, String reason) {
        ZoneId zone = support.zone(cu.companyId());
        Instant now = Instant.now();
        LocalDate today = LocalDate.now(zone);
        for (Shift shift : shifts.findLiveForMember(membershipId, from.isBefore(today) ? today : from, to)) {
            Schedule s = support.schedule(cu, shift.getScheduleId());
            if (shift.isDayOff()) {
                removeShift(cu, s, zone, shift.getId());
                continue;
            }
            if (!shift.getStartsAt().isAfter(now)) continue;
            String before = describe(shift, zone);
            // La nota era para esa persona: no queda en la vacante (está en el historial, que ven solo los encargados)
            shift.assign(null, shift.getShiftType(), shift.getWorkDate(), shift.getStartsAt(), shift.getEndsAt(),
                    shift.getBreakStartsAt(), shift.getBreakEndsAt(), false, null, cu.userId());
            if (!s.isPublished()) continue;
            shift.markModified();
            events.publishEvent(new ShiftChangedEvent(cu.companyId(), shift.getId(), reason));
            Map<String, Object> details = new LinkedHashMap<>();
            details.put("shiftId", shift.getId());
            details.put("before", before);
            details.put("after", describe(shift, zone));
            audit.record(cu.companyId(), cu.userId(), "SHIFT_UPDATED", SchedulingSupport.AUDIT_ENTITY, s.getId(), details);
        }
    }

    // ------------------------------------------------------------------ copias

    /** Copia días o semanas (de este mes o de otro) conservando el desplazamiento entre fechas. */
    @Transactional
    public CopyResult copy(CurrentUser cu, Long scheduleId, CopyRequest req) {
        if (req.sourceTo().isBefore(req.sourceFrom())) throw new InvalidRequestException("El rango de origen es inválido.");
        if (ChronoUnit.DAYS.between(req.sourceFrom(), req.sourceTo()) > 30) {
            throw new InvalidRequestException("Se pueden copiar como máximo 31 días por vez.");
        }
        long offset = ChronoUnit.DAYS.between(req.sourceFrom(), req.targetFrom());

        Schedule s = support.schedule(cu, scheduleId);
        Long branchId = s.getBranch().getId();
        Long sourceBranchId = req.sourceBranchId() == null ? branchId : branches.find(cu.companyId(), req.sourceBranchId()).getId();
        boolean otherBranch = !sourceBranchId.equals(branchId);
        if (offset == 0 && !otherBranch) throw new InvalidRequestException("El destino debe ser distinto del origen.");
        List<Shift> source = shifts.findLiveByBranchAndDates(sourceBranchId, req.sourceFrom(), req.sourceTo());
        // Desde otra sucursal el personal es distinto: los turnos llegan como vacantes para asignar.
        CopyResult result = copyShifts(cu, s, source, d -> List.of(d.plusDays(offset)), otherBranch);
        if (s.isPublished() && result.created() > 0) {
            audit.record(cu.companyId(), cu.userId(), "SHIFTS_COPIED", SchedulingSupport.AUDIT_ENTITY, s.getId(),
                    Map.of("from", req.sourceFrom().toString(), "to", req.sourceTo().toString(),
                            "target", req.targetFrom().toString(), "created", result.created(),
                            "sourceBranch", otherBranch ? branches.find(cu.companyId(), sourceBranchId).getName() : ""));
        }
        return result;
    }

    /**
     * Duplica el mes anterior respetando el día de la semana: cada fecha toma los turnos de 4 semanas antes
     * (o 5, si 4 semanas antes todavía cae en el mes nuevo).
     */
    @Transactional
    public CopyResult copyPreviousMonth(CurrentUser cu, Schedule target, Schedule previous) {
        YearMonth next = target.period();
        List<Shift> source = shifts.findLiveBySchedule(previous.getId());
        return copyShifts(cu, target, source, d -> {
            List<LocalDate> out = new ArrayList<>(2);
            if (YearMonth.from(d.plusDays(28)).equals(next)) out.add(d.plusDays(28));
            if (YearMonth.from(d.plusDays(35)).equals(next) && YearMonth.from(d.plusDays(7)).equals(next)) out.add(d.plusDays(35));
            return out;
        }, false);
    }

    private CopyResult copyShifts(CurrentUser cu, Schedule s, List<Shift> source,
                                  Function<LocalDate, List<LocalDate>> targets, boolean asVacant) {
        ZoneId zone = support.zone(cu.companyId());
        int created = 0, skipped = 0;
        List<String> reasons = new ArrayList<>();
        Map<Long, Membership> affected = new LinkedHashMap<>();

        for (Shift src : source) {
            for (LocalDate date : targets.apply(src.getWorkDate())) {
                if (!s.contains(date)) continue; // fuera del mes del calendario: no aplica
                if (asVacant && src.isDayOff()) continue; // un franco sin persona no tiene sentido
                Membership m = asVacant ? null : src.getMembership();
                String who = m == null ? "Vacante" : m.getUser().getFirstName() + " " + m.getUser().getLastName();
                LocalTime st = src.isDayOff() ? null : src.getStartsAt().atZone(zone).toLocalTime();
                LocalTime et = src.isDayOff() ? null : src.getEndsAt().atZone(zone).toLocalTime();
                ShiftRequest req = new ShiftRequest(m == null ? null : m.getId(), date,
                        src.getShiftType() == null ? null : src.getShiftType().getId(), st, et, src.isDayOff(),
                        asVacant && src.getMembership() != null ? null : src.getNotes(), // la nota de una persona no pasa a la vacante
                        SplitTimes.local(src.getBreakStartsAt(), zone), SplitTimes.local(src.getBreakEndsAt(), zone));
                try {
                    if (m != null && !m.isActive()) throw new ConflictException("está dado de baja");
                    Shift copy = new Shift(s, m, cu.userId());
                    apply(cu, s, copy, req, zone);
                    shifts.save(copy);
                    created++;
                    if (m != null) affected.put(m.getId(), m);
                } catch (ConflictException | InvalidRequestException | NotFoundException e) {
                    skipped++;
                    if (reasons.size() < MAX_REASONS) reasons.add(who + " (" + date.format(DAY) + "): " + e.getMessage());
                }
            }
        }
        if (s.isPublished() && created > 0) {
            notifyChange(cu, s, affected.values(), "Se agregaron turnos a tu horario",
                    "Revisá el horario de " + SchedulingSupport.monthLabel(s.period()) + ".");
        }
        return new CopyResult(created, skipped, reasons);
    }

    // ------------------------------------------------------------------ reglas

    /** Valida la solicitud contra las reglas de planificación y la aplica al turno. */
    private void apply(CurrentUser cu, Schedule s, Shift shift, ShiftRequest req, ZoneId zone) {
        LocalDate date = req.workDate();
        if (!s.contains(date)) throw new InvalidRequestException("La fecha no pertenece al mes del calendario.");
        Membership m = req.membershipId() == null ? null : member(cu, req.membershipId());
        if (m != null) memberships.lock(m.getId());
        if (m != null && !m.isActive() && !m.equals(shift.getMembership())) {
            throw new ConflictException("El empleado está dado de baja.");
        }
        // Los encargados no tienen horario: solo se planifica a los empleados
        if (m != null && m.getRole().manages()) {
            throw new ConflictException("Los encargados no tienen horario: asigná el turno a un empleado.");
        }
        // Vacaciones aprobadas: ese día la persona no trabaja (ni franco: el día ya es de vacaciones)
        if (m != null && !vacations.findApproved(List.of(m.getId()), date, date).isEmpty()) {
            throw new ConflictException(m.getUser().getFirstName() + " " + m.getUser().getLastName()
                    + " está de vacaciones el " + date.format(DAY) + ".");
        }
        // Falta o licencia: no se le asignan turnos (el que ya tenía ese día sí se puede corregir)
        boolean sameDaySamePerson = m != null && m.equals(shift.getMembership()) && date.equals(shift.getWorkDate());
        if (m != null && !sameDaySamePerson && !absences.findConfirmed(List.of(m.getId()), date, date).isEmpty()) {
            throw new ConflictException(m.getUser().getFirstName() + " " + m.getUser().getLastName()
                    + " está ausente el " + date.format(DAY) + ".");
        }
        ShiftType type = req.shiftTypeId() == null ? null : shiftTypes.find(cu.companyId(), req.shiftTypeId());
        if (type != null && !type.isActive() && !type.equals(shift.getShiftType())) {
            throw new ConflictException("El tipo de turno \"" + type.getName() + "\" está desactivado.");
        }
        boolean dayOff = req.dayOff() || (type != null && type.isDayOff());
        if (m == null && dayOff) throw new InvalidRequestException("Un franco necesita un empleado asignado.");
        Long excludeId = shift.getId();
        // Las horas registradas son de quien lo trabajó, ese día: no pasan con el turno a otra persona ni a otra fecha
        boolean moved = excludeId != null && (!Objects.equals(m, shift.getMembership()) || !date.equals(shift.getWorkDate())
                || dayOff != shift.isDayOff());
        if (moved && workRecords.existsByShiftId(excludeId)) {
            throw new ConflictException("Ese turno ya tiene horas registradas: quitalas antes en «Horas» para cambiar la persona o el día.");
        }
        String who = m == null ? null : m.getUser().getFirstName() + " " + m.getUser().getLastName();

        Instant start = null, end = null, breakStart = null, breakEnd = null;
        if (!dayOff) {
            boolean ownTimes = req.startTime() != null || req.endTime() != null;
            LocalTime st = req.startTime() != null ? req.startTime() : type == null ? null : type.getDefaultStart();
            LocalTime et = req.endTime() != null ? req.endTime() : type == null ? null : type.getDefaultEnd();
            // Pausa del horario cortado: la que se envía o, si se usan las horas del tipo, la del tipo.
            boolean ownBreak = req.breakStart() != null || req.breakEnd() != null;
            LocalTime bs = ownBreak ? req.breakStart() : ownTimes || type == null ? null : type.getDefaultBreakStart();
            LocalTime be = ownBreak ? req.breakEnd() : ownTimes || type == null ? null : type.getDefaultBreakEnd();
            if (st == null || et == null) throw new InvalidRequestException("Indicá el horario de inicio y de fin.");
            if ((bs == null) != (be == null)) {
                throw new InvalidRequestException("En un horario cortado indicá la salida del primer tramo y la entrada del segundo.");
            }
            if (bs != null) {
                SplitTimes.Instants x = SplitTimes.resolve(date, st, bs, be, et, zone);
                start = x.start();
                breakStart = x.breakStart();
                breakEnd = x.breakEnd();
                end = x.end();
            } else {
                if (st.equals(et)) throw new InvalidRequestException("El inicio y el fin no pueden ser iguales.");
                LocalDate endDate = et.isAfter(st) ? date : date.plusDays(1); // turno nocturno
                start = ZonedDateTime.of(date, st, zone).toInstant();
                end = ZonedDateTime.of(endDate, et, zone).toInstant();
            }
            // Dentro del horario de apertura. Un turno que ya estaba puede conservar sus horas (p. ej. para cambiar la persona)
            boolean sameTimes = excludeId != null && date.equals(shift.getWorkDate()) && start.equals(shift.getStartsAt())
                    && end.equals(shift.getEndsAt()) && Objects.equals(breakStart, shift.getBreakStartsAt())
                    && Objects.equals(breakEnd, shift.getBreakEndsAt());
            var opening = s.getBranch().openingOn(date); // el que regía ese día: lo ya trabajado se puede corregir
            if (!sameTimes && !SchedulingSupport.withinOpening(opening, zone, start, breakStart, breakEnd, end)) {
                throw new ConflictException("Queda fuera del horario del local: el " + date.format(DAY) + " "
                        + s.getBranch().getName() + " " + opening.describe(date) + ".");
            }
            // La superposición se mide con el turno completo: la pausa no se usa para otro turno.
            if (m != null && shifts.overlaps(m.getId(), start, end, excludeId)) {
                throw new ConflictException(who + " ya tiene un turno que se superpone con ese horario.");
            }
            // Horas extras aprobadas: contarían dos veces. Un turno que ya estaba así se puede corregir sin cambiar horas ni persona
            boolean untouched = sameTimes && m != null && m.equals(shift.getMembership());
            if (m != null && !untouched && overtime.overlapsApproved(m.getId(), start, end)) {
                throw new ConflictException(who + " tiene horas extras aprobadas en ese horario: anulalas antes, en «Horas».");
            }
        }
        List<Shift> sameDay = m == null ? List.of() : shifts.findOthersOnDate(m.getId(), date, excludeId);
        if (dayOff && !sameDay.isEmpty()) {
            throw new ConflictException(who + " ya tiene turnos asignados ese día.");
        }
        if (!dayOff && sameDay.stream().anyMatch(Shift::isDayOff)) {
            throw new ConflictException(who + " tiene franco ese día.");
        }
        String notes = req.notes() == null || req.notes().isBlank() ? null : req.notes().trim();
        shift.assign(m, type, date, start, end, breakStart, breakEnd, dayOff, notes, cu.userId());
    }

    private Membership member(CurrentUser cu, Long membershipId) {
        return memberships.findInCompany(membershipId, cu.companyId())
                .orElseThrow(() -> new NotFoundException("Empleado no encontrado"));
    }

    private Shift live(Schedule s, Long shiftId) {
        return shifts.findInSchedule(shiftId, s.getId())
                .filter(x -> x.getStatus() != Shift.Status.CANCELLED)
                .orElseThrow(() -> new NotFoundException("Turno no encontrado"));
    }

    /** Texto legible del turno para historial y notificaciones. */
    public static String describe(Shift s, ZoneId zone) {
        var mm = s.getMembership();
        String who = mm == null ? "Vacante" : mm.getUser().getFirstName() + " " + mm.getUser().getLastName();
        String what = s.timeLabel(zone)
                + (s.isDayOff() || s.getShiftType() == null ? "" : " (" + s.getShiftType().getName() + ")");
        return who + " · " + s.getWorkDate().format(DAY) + " · " + what + noteMarker(s);
    }

    private static String noteMarker(Shift s) {
        return s.getNotes() == null ? "" : " · " + s.getNotes();
    }

    private void notifyChange(CurrentUser cu, Schedule s, Collection<Membership> members, String title, String body) {
        List<Long> userIds = members.stream().filter(Objects::nonNull).filter(Membership::isActive).distinct()
                .map(m -> m.getUser().getId()).filter(id -> !id.equals(cu.userId())).toList();
        notifications.notify(cu.companyId(), userIds, NotificationType.SHIFT_CHANGED,
                title + " (" + SchedulingSupport.monthLabel(s.period()) + ")", body, SchedulingSupport.AUDIT_ENTITY, s.getId());
    }
}
