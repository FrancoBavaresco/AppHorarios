package com.shiftmanager.statistics;

import com.shiftmanager.audit.AuditService;
import com.shiftmanager.branch.Branch;
import com.shiftmanager.branch.BranchService;
import com.shiftmanager.common.error.ConflictException;
import com.shiftmanager.common.error.InvalidRequestException;
import com.shiftmanager.common.error.NotFoundException;
import com.shiftmanager.common.security.CurrentUser;
import com.shiftmanager.common.time.LocalRange;
import com.shiftmanager.employee.Membership;
import com.shiftmanager.employee.MembershipRepository;
import com.shiftmanager.scheduling.ScheduleRepository;
import com.shiftmanager.scheduling.SchedulingSupport;
import com.shiftmanager.scheduling.Shift;
import com.shiftmanager.scheduling.ShiftRepository;
import com.shiftmanager.statistics.WorkRecordDtos.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Fichaje: cada persona marca su entrada y su salida desde la app. La entrada se asocia al turno publicado que
 * corresponde en ese momento (desde {@link #EARLY_WINDOW} antes de que empiece hasta que termina); si no hay ninguno,
 * queda como horas sin turno. El resultado es un {@link WorkRecord} con origen CLOCK, que el encargado puede corregir.
 */
@Service
public class ClockService {
    static final Duration EARLY_WINDOW = Duration.ofHours(2);

    private final WorkRecordRepository repo;
    private final ShiftRepository shifts;
    private final ScheduleRepository schedules;
    private final MembershipRepository memberships;
    private final BranchService branches;
    private final SchedulingSupport support;
    private final AuditService audit;
    private final WorkRecordService records;
    private final Clock clock;

    public ClockService(WorkRecordRepository repo, ShiftRepository shifts, ScheduleRepository schedules,
                        MembershipRepository memberships, BranchService branches, SchedulingSupport support,
                        AuditService audit, WorkRecordService records, Optional<Clock> clock) {
        this.records = records;
        this.repo = repo;
        this.shifts = shifts;
        this.schedules = schedules;
        this.memberships = memberships;
        this.branches = branches;
        this.support = support;
        this.audit = audit;
        this.clock = clock.orElse(Clock.systemUTC());
    }

    @Transactional(readOnly = true)
    public ClockStatus status(CurrentUser cu) {
        ZoneId zone = support.zone(cu.companyId());
        Instant now = now();
        Optional<WorkRecord> open = repo.findOpen(cu.membershipId());
        Shift s = open.map(WorkRecord::getShift).orElseGet(() -> current(cu, now).orElse(null));
        return new ClockStatus(open.map(w -> WorkRecordService.toResponse(w, zone, records.names(List.of(w)))).orElse(null),
                s == null ? null : toClockShift(s, zone), now);
    }

    @Transactional
    public WorkRecordResponse clockIn(CurrentUser cu) {
        ZoneId zone = support.zone(cu.companyId());
        Instant now = now();
        if (repo.findOpen(cu.membershipId()).isPresent()) throw new ConflictException("Ya fichaste la entrada: marcá la salida primero.");
        Membership m = memberships.findInCompany(cu.membershipId(), cu.companyId()).orElseThrow(() -> new NotFoundException("Membresía no encontrada"));
        if (repo.overlaps(m.getId(), now, now.plus(1, ChronoUnit.MINUTES), null)) {
            throw new ConflictException("Ya hay horas registradas para vos en este momento.");
        }
        Shift s = current(cu, now).orElse(null);
        WorkRecord w;
        if (s != null) {
            Branch b = schedules.findById(s.getScheduleId()).orElseThrow().getBranch();
            w = new WorkRecord(m, b, s, s.getWorkDate(), now, null, null, cu.userId(), WorkRecord.Source.CLOCK);
        } else {
            LocalDate today = LocalDate.ofInstant(now, zone);
            w = new WorkRecord(m, branches.branchOn(m.getId(), today), null, today, now, null, null, cu.userId(), WorkRecord.Source.CLOCK);
        }
        repo.save(w);
        audit.record(cu.companyId(), cu.userId(), "CLOCK_IN", WorkRecordService.ENTITY, w.getId(), WorkRecordService.details(w, zone));
        return WorkRecordService.toResponse(w, zone, records.names(List.of(w)));
    }

    @Transactional
    public WorkRecordResponse clockOut(CurrentUser cu) {
        ZoneId zone = support.zone(cu.companyId());
        Instant now = now();
        WorkRecord w = repo.findOpen(cu.membershipId()).orElseThrow(() -> new ConflictException("No tenés una entrada abierta."));
        if (!now.isAfter(w.getStartsAt())) throw new InvalidRequestException("Esperá al menos un minuto desde la entrada.");
        if (Duration.between(w.getStartsAt(), now).compareTo(LocalRange.MAX) > 0) {
            throw new ConflictException("La entrada abierta tiene más de 16 horas: pedile al encargado que la corrija.");
        }
        w.close(now, cu.userId());
        audit.record(cu.companyId(), cu.userId(), "CLOCK_OUT", WorkRecordService.ENTITY, w.getId(), WorkRecordService.details(w, zone));
        return WorkRecordService.toResponse(w, zone, records.names(List.of(w)));
    }

    /** Turno propio publicado que abarca este momento (o empieza dentro de la ventana), todavía sin horas registradas. */
    private Optional<Shift> current(CurrentUser cu, Instant now) {
        LocalDate today = LocalDate.ofInstant(now, support.zone(cu.companyId()));
        List<Shift> candidates = shifts.findForCalendar(cu.companyId(), today.minusDays(1), today.plusDays(1), true, null).stream()
                .filter(s -> !s.isDayOff() && s.getMembership().getId().equals(cu.membershipId()))
                .filter(s -> !now.isBefore(s.getStartsAt().minus(EARLY_WINDOW)) && now.isBefore(s.getEndsAt()))
                .toList();
        return candidates.stream().filter(s -> !repo.existsByShiftId(s.getId()))
                .min(Comparator.comparing(s -> Duration.between(s.getStartsAt(), now).abs()));
    }

    private ClockShift toClockShift(Shift s, ZoneId zone) {
        LocalDateTime st = s.getStartsAt().atZone(zone).toLocalDateTime(), en = s.getEndsAt().atZone(zone).toLocalDateTime();
        Branch b = schedules.findById(s.getScheduleId()).map(sc -> sc.getBranch()).orElse(null);
        return new ClockShift(s.getId(), s.getWorkDate(), st.toLocalTime(), en.toLocalTime(), en.toLocalDate().isAfter(s.getWorkDate()),
                b == null ? null : b.getName());
    }

    /** Al minuto: las marcas se muestran y se comparan en minutos. */
    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MINUTES);
    }
}
