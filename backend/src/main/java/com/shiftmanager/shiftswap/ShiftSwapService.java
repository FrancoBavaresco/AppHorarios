package com.shiftmanager.shiftswap;

import com.shiftmanager.audit.AuditService;
import com.shiftmanager.auth.User;
import com.shiftmanager.auth.UserRepository;
import com.shiftmanager.common.error.ConflictException;
import com.shiftmanager.common.error.InvalidRequestException;
import com.shiftmanager.common.error.NotFoundException;
import com.shiftmanager.common.security.CurrentUser;
import com.shiftmanager.employee.Membership;
import com.shiftmanager.employee.MembershipRepository;
import com.shiftmanager.notification.NotificationService;
import com.shiftmanager.notification.NotificationType;
import com.shiftmanager.scheduling.*;
import com.shiftmanager.shiftswap.SwapDtos.*;
import org.springframework.context.event.EventListener;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.util.*;
import java.util.stream.Collectors;

/**
 * RF-06: intercambio de turnos. El compañero acepta o rechaza; el encargado aprueba o rechaza en forma definitiva.
 * Solo se ofrecen turnos publicados, futuros y sin cambios previos. Al aprobar se vuelve a validar todo y se
 * invalidan las demás solicitudes abiertas sobre esos turnos (nunca se aprueban dos intercambios incompatibles).
 */
@Service
public class ShiftSwapService {
    static final String ENTITY = "ShiftSwap";
    private static final String SCHEDULE_ENTITY = "Schedule";

    private final ShiftSwapRepository swaps;
    private final ShiftRepository shifts;
    private final ScheduleRepository schedules;
    private final MembershipRepository memberships;
    private final UserRepository users;
    private final SchedulingSupport support;
    private final AuditService audit;
    private final NotificationService notifications;

    private final com.shiftmanager.vacation.VacationRequestRepository vacations;
    private final com.shiftmanager.absence.AbsenceRepository absences;
    private final com.shiftmanager.overtime.OvertimeRepository overtime;
    private final com.shiftmanager.branch.BranchService branches;

    public ShiftSwapService(ShiftSwapRepository swaps, ShiftRepository shifts, ScheduleRepository schedules,
                            MembershipRepository memberships, UserRepository users, SchedulingSupport support,
                            AuditService audit, NotificationService notifications, com.shiftmanager.vacation.VacationRequestRepository vacations,
                            com.shiftmanager.absence.AbsenceRepository absences,
                            com.shiftmanager.overtime.OvertimeRepository overtime, com.shiftmanager.branch.BranchService branches) {
        this.overtime = overtime;
        this.branches = branches;
        this.absences = absences;
        this.vacations = vacations;
        this.swaps = swaps;
        this.shifts = shifts;
        this.schedules = schedules;
        this.memberships = memberships;
        this.users = users;
        this.support = support;
        this.audit = audit;
        this.notifications = notifications;
    }

    // ------------------------------------------------------------------ consultas

    @Transactional(readOnly = true)
    public List<SwapResponse> mine(CurrentUser cu) {
        return toResponses(cu, swaps.findForMember(cu.companyId(), cu.membershipId()));
    }

    /** Encargados: pendientes de aprobación primero, luego el historial reciente. */
    @Transactional(readOnly = true)
    public List<SwapResponse> all(CurrentUser cu, boolean pendingOnly) {
        List<ShiftSwap> list = pendingOnly
                ? swaps.findByStatus(cu.companyId(), List.of(ShiftSwap.Status.PENDING_MANAGER))
                : swaps.findRecent(cu.companyId());
        return toResponses(cu, list);
    }

    // ------------------------------------------------------------------ flujo

    @Transactional
    public SwapResponse request(CurrentUser cu, SwapRequest req) {
        Shift mine = shift(cu, req.requesterShiftId());
        Shift theirs = shift(cu, req.targetShiftId());
        if (mine.isVacant() || !mine.getMembership().getId().equals(cu.membershipId())) {
            throw new InvalidRequestException("Elegí uno de tus turnos.");
        }
        if (theirs.isVacant() || theirs.getMembership().getId().equals(cu.membershipId())) {
            throw new InvalidRequestException("Elegí un turno de otro compañero.");
        }
        ensureVisible(cu, theirs);
        if (mine.isDayOff() && theirs.isDayOff()) throw new InvalidRequestException("No tiene sentido intercambiar dos francos.");
        ensureSwappable(mine, "Tu turno");
        ensureSwappable(theirs, "El turno de tu compañero");
        boolean duplicated = swaps.findOpenInvolving(List.of(mine.getId())).stream()
                .anyMatch(w -> w.getTargetShift().getId().equals(theirs.getId()) || w.getRequesterShift().getId().equals(theirs.getId()));
        if (duplicated) throw new ConflictException("Ya hay una solicitud abierta entre esos turnos.");
        ensureFeasible(mine, theirs);

        String message = req.message() == null || req.message().isBlank() ? null : req.message().trim();
        ShiftSwap w = swaps.save(new ShiftSwap(mine, theirs, message));
        ZoneId zone = support.zone(cu.companyId());
        audit.record(cu.companyId(), cu.userId(), "SWAP_REQUESTED", ENTITY, w.getId(), details(w, zone));
        notifications.notify(cu.companyId(), List.of(w.getTarget().getUser().getId()), NotificationType.SWAP_REQUESTED,
                name(w.getRequester()) + " te propone un intercambio",
                summary(w, zone) + (message == null ? "" : " — «" + message + "»"), ENTITY, w.getId());
        return toResponse(cu, w, names(List.of()));
    }

    /** noRollbackFor: si al revalidar ya no es posible, la solicitud queda invalidada aunque se responda con error. */
    @Transactional(noRollbackFor = ConflictException.class)
    public SwapResponse respond(CurrentUser cu, Long id, boolean accept) {
        ShiftSwap w = find(cu, id);
        if (!w.getTarget().getId().equals(cu.membershipId())) throw new AccessDeniedException("Solo responde el compañero.");
        expect(w, ShiftSwap.Status.PENDING_PEER);
        ZoneId zone = support.zone(cu.companyId());
        if (accept) {
            revalidateOrInvalidate(cu, w, zone);
        }
        w.peerResponse(accept, Instant.now());
        audit.record(cu.companyId(), cu.userId(), accept ? "SWAP_PEER_ACCEPTED" : "SWAP_PEER_REJECTED", ENTITY, w.getId(), null);
        notifications.notify(cu.companyId(), List.of(w.getRequester().getUser().getId()),
                accept ? NotificationType.SWAP_PEER_ACCEPTED : NotificationType.SWAP_PEER_REJECTED,
                name(w.getTarget()) + (accept ? " aceptó el intercambio: falta la aprobación del encargado" : " rechazó el intercambio"),
                summary(w, zone), ENTITY, w.getId());
        if (accept) {
            List<Long> managers = memberships.findActiveManagers(cu.companyId()).stream()
                    .map(m -> m.getUser().getId()).filter(uid -> !uid.equals(cu.userId())).toList();
            notifications.notify(cu.companyId(), managers, NotificationType.SWAP_PEER_ACCEPTED,
                    "Intercambio para aprobar: " + name(w.getRequester()) + " ↔ " + name(w.getTarget()),
                    summary(w, zone), ENTITY, w.getId());
        }
        return toResponse(cu, w, names(List.of()));
    }

    @Transactional
    public SwapResponse cancel(CurrentUser cu, Long id) {
        ShiftSwap w = find(cu, id);
        if (!w.getRequester().getId().equals(cu.membershipId())) throw new AccessDeniedException("Solo cancela quien la pidió.");
        if (!w.getStatus().isOpen()) throw new ConflictException("La solicitud ya no está pendiente.");
        w.close(ShiftSwap.Status.CANCELLED);
        audit.record(cu.companyId(), cu.userId(), "SWAP_CANCELLED", ENTITY, w.getId(), null);
        notifications.notify(cu.companyId(), List.of(w.getTarget().getUser().getId()), NotificationType.SWAP_CANCELLED,
                name(w.getRequester()) + " canceló la solicitud de intercambio", summary(w, support.zone(cu.companyId())),
                ENTITY, w.getId());
        return toResponse(cu, w, names(List.of()));
    }

    @Transactional(noRollbackFor = ConflictException.class)
    public SwapResponse decide(CurrentUser cu, Long id, boolean approve, ManagerDecision decision) {
        ShiftSwap w = find(cu, id);
        expect(w, ShiftSwap.Status.PENDING_MANAGER);
        ZoneId zone = support.zone(cu.companyId());
        String comment = decision == null || decision.comment() == null || decision.comment().isBlank() ? null : decision.comment().trim();
        Shift a = w.getRequesterShift(), b = w.getTargetShift();

        if (approve) {
            revalidateOrInvalidate(cu, w, zone);
            String beforeA = ShiftService.describe(a, zone), beforeB = ShiftService.describe(b, zone);
            a.swapWith(b, cu.userId());
            Map<String, Object> d1 = new LinkedHashMap<>(), d2 = new LinkedHashMap<>();
            d1.put("shiftId", a.getId()); d2.put("shiftId", b.getId());
            d1.put("swapId", w.getId()); d1.put("before", beforeA); d1.put("after", ShiftService.describe(a, zone));
            d2.put("swapId", w.getId()); d2.put("before", beforeB); d2.put("after", ShiftService.describe(b, zone));
            audit.record(cu.companyId(), cu.userId(), "SHIFT_SWAPPED", SCHEDULE_ENTITY, a.getScheduleId(), d1);
            audit.record(cu.companyId(), cu.userId(), "SHIFT_SWAPPED", SCHEDULE_ENTITY, b.getScheduleId(), d2);
        }
        w.managerResponse(approve, cu.userId(), comment, Instant.now());
        audit.record(cu.companyId(), cu.userId(), approve ? "SWAP_APPROVED" : "SWAP_REJECTED", ENTITY, w.getId(),
                comment == null ? null : Map.of("comment", comment));
        notifications.notify(cu.companyId(), List.of(w.getRequester().getUser().getId(), w.getTarget().getUser().getId()),
                approve ? NotificationType.SWAP_APPROVED : NotificationType.SWAP_REJECTED,
                approve ? "Se aprobó el intercambio de turnos" : "El encargado rechazó el intercambio de turnos",
                summary(w, zone) + (comment == null ? "" : " — «" + comment + "»"), ENTITY, w.getId());

        if (approve) invalidate(cu.companyId(), cu.userId(), List.of(a.getId(), b.getId()), w.getId(),
                "uno de los turnos ya se intercambió");
        return toResponse(cu, w, names(List.of(cu.userId())));
    }

    /** Un encargado modificó o quitó un turno publicado. */
    @EventListener
    public void onShiftChanged(ShiftChangedEvent e) {
        invalidate(e.companyId(), null, List.of(e.shiftId()), null, e.reason());
    }

    // ------------------------------------------------------------------ reglas

    private void ensureSwappable(Shift s, String label) {
        Schedule sc = schedules.findById(s.getScheduleId()).orElseThrow();
        ZoneId zone = support.zone(s.getCompanyId());
        if (!sc.isPublished()) throw new ConflictException(label + " no está en un horario publicado.");
        if (s.getStatus() != Shift.Status.ACTIVE) throw new ConflictException(label + " ya fue modificado o intercambiado.");
        if (!CalendarService.swappable(s, sc, Instant.now(), LocalDate.now(zone))) {
            throw new ConflictException(label + " ya empezó o pertenece a alguien dado de baja.");
        }
    }

    /** Después del cambio ninguno de los dos puede quedar con turnos superpuestos ni con franco y turno el mismo día. */
    private void ensureFeasible(Shift mine, Shift theirs) {
        List<Long> both = List.of(mine.getId(), theirs.getId());
        // Siempre en el mismo orden, para que dos aprobaciones cruzadas no se traben entre sí
        java.util.stream.Stream.of(mine.getMembership().getId(), theirs.getMembership().getId()).sorted().forEach(memberships::lock);
        fits(mine.getMembership(), theirs, both);
        fits(theirs.getMembership(), mine, both);
    }

    private void fits(Membership who, Shift incoming, List<Long> exclude) {
        String name = name(who);
        if (!vacations.findApproved(List.of(who.getId()), incoming.getWorkDate(), incoming.getWorkDate()).isEmpty()) {
            throw new ConflictException(name + " está de vacaciones ese día.");
        }
        if (!absences.findConfirmed(List.of(who.getId()), incoming.getWorkDate(), incoming.getWorkDate()).isEmpty()) {
            throw new ConflictException(name + " no está disponible ese día.");
        }
        List<Shift> sameDay = shifts.findOnDateExcluding(who.getId(), incoming.getWorkDate(), exclude);
        if (incoming.isDayOff()) {
            if (!sameDay.isEmpty()) throw new ConflictException(name + " tiene otro turno ese día y no puede tomar el franco.");
            return;
        }
        if (sameDay.stream().anyMatch(Shift::isDayOff)) throw new ConflictException(name + " tiene franco ese día.");
        if (shifts.overlapsExcluding(who.getId(), incoming.getStartsAt(), incoming.getEndsAt(), exclude)) {
            throw new ConflictException(name + " tiene otro turno que se superpone con ese horario.");
        }
        if (overtime.overlapsApproved(who.getId(), incoming.getStartsAt(), incoming.getEndsAt())) {
            throw new ConflictException(name + " tiene horas extras aprobadas en ese horario.");
        }
    }

    /**
     * Solo se pide el turno de alguien cuya planilla se puede ver en «Compañeros» (ver CalendarService.view): la sucursal
     * propia o una donde se tienen turnos publicados cerca de esa fecha. Si no, la respuesta mostraría horarios ajenos.
     */
    private void ensureVisible(CurrentUser cu, Shift theirs) {
        LocalDate day = theirs.getWorkDate();
        Long branch = schedules.findById(theirs.getScheduleId()).orElseThrow().getBranch().getId();
        LocalDate today = LocalDate.now(support.zone(cu.companyId()));
        for (LocalDate on : List.of(today, day.withDayOfMonth(1), day)) {
            var own = branches.branchOn(cu.membershipId(), on);
            if (own != null && own.getId().equals(branch)) return;
        }
        if (shifts.findForCalendar(cu.companyId(), day.minusDays(31), day.plusDays(31), true, branch, cu.membershipId()).isEmpty()) {
            throw new com.shiftmanager.common.error.ForbiddenException("Solo podés intercambiar turnos con compañeros de tu sucursal o de una donde tengas turnos.");
        }
    }

    /** Antes de avanzar se vuelve a validar; si ya no es posible, la solicitud queda invalidada (y se informa). */
    private void revalidateOrInvalidate(CurrentUser cu, ShiftSwap w, ZoneId zone) {
        try {
            ensureSwappable(w.getRequesterShift(), "El turno de " + name(w.getRequester()));
            ensureSwappable(w.getTargetShift(), "El turno de " + name(w.getTarget()));
            if (!w.getRequester().isActive() || !w.getTarget().isActive()) throw new ConflictException("Uno de los empleados está dado de baja.");
            ensureFeasible(w.getRequesterShift(), w.getTargetShift());
        } catch (ConflictException e) {
            invalidateOne(w, cu.userId(), e.getMessage());
            throw new ConflictException("El intercambio ya no es posible: " + e.getMessage());
        }
    }

    private void invalidate(Long companyId, Long actorId, Collection<Long> shiftIds, Long exceptSwapId, String reason) {
        for (ShiftSwap other : swaps.findOpenInvolving(shiftIds)) {
            if (!other.getCompanyId().equals(companyId) || other.getId().equals(exceptSwapId)) continue;
            invalidateOne(other, actorId, reason);
        }
    }

    private void invalidateOne(ShiftSwap w, Long actorId, String reason) {
        w.close(ShiftSwap.Status.INVALIDATED);
        audit.record(w.getCompanyId(), actorId, "SWAP_INVALIDATED", ENTITY, w.getId(), Map.of("reason", reason));
        notifications.notify(w.getCompanyId(), List.of(w.getRequester().getUser().getId(), w.getTarget().getUser().getId()),
                NotificationType.SWAP_INVALIDATED, "Una solicitud de intercambio quedó sin efecto",
                summary(w, support.zone(w.getCompanyId())) + " — " + reason, ENTITY, w.getId());
    }

    // ------------------------------------------------------------------ helpers

    private Shift shift(CurrentUser cu, Long id) {
        return shifts.findInCompany(id, cu.companyId()).orElseThrow(() -> new NotFoundException("Turno no encontrado"));
    }

    private ShiftSwap find(CurrentUser cu, Long id) {
        ShiftSwap w = swaps.findInCompany(id, cu.companyId()).orElseThrow(() -> new NotFoundException("Solicitud no encontrada"));
        boolean involved = w.getRequester().getId().equals(cu.membershipId()) || w.getTarget().getId().equals(cu.membershipId());
        if (!cu.isManager() && !involved) throw new NotFoundException("Solicitud no encontrada");
        return w;
    }

    private static void expect(ShiftSwap w, ShiftSwap.Status status) {
        if (w.getStatus() != status) throw new ConflictException("La solicitud ya no está en ese paso.");
    }

    private static String name(Membership m) {
        return m.getUser().getFirstName() + " " + m.getUser().getLastName();
    }

    private Map<String, Object> details(ShiftSwap w, ZoneId zone) {
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("requesterShift", ShiftService.describe(w.getRequesterShift(), zone));
        d.put("targetShift", ShiftService.describe(w.getTargetShift(), zone));
        return d;
    }

    /** Ej.: "tu 12/01 06:00–14:00 por el 14/01 14:00–22:00 de Pedro". Usa los titulares originales. */
    private String summary(ShiftSwap w, ZoneId zone) {
        return name(w.getRequester()) + " (" + when(w.getRequesterShift(), zone) + ") ↔ "
                + name(w.getTarget()) + " (" + when(w.getTargetShift(), zone) + ")";
    }

    private static String when(Shift s, ZoneId zone) {
        String day = String.format("%02d/%02d", s.getWorkDate().getDayOfMonth(), s.getWorkDate().getMonthValue());
        return s.isDayOff() ? day + " franco" : day + " " + s.timeLabel(zone);
    }

    private Map<Long, String> names(Collection<Long> userIds) {
        return users.findAllById(new HashSet<>(userIds)).stream()
                .collect(Collectors.toMap(User::getId, u -> u.getFirstName() + " " + u.getLastName()));
    }

    private List<SwapResponse> toResponses(CurrentUser cu, List<ShiftSwap> list) {
        Map<Long, String> managerNames = names(list.stream().map(ShiftSwap::getManagerId).filter(Objects::nonNull).toList());
        return list.stream().map(w -> toResponse(cu, w, managerNames)).toList();
    }

    private SwapResponse toResponse(CurrentUser cu, ShiftSwap w, Map<Long, String> managerNames) {
        ZoneId zone = support.zone(cu.companyId());
        Map<Long, String> branchBySchedule = new HashMap<>();
        boolean isTarget = w.getTarget().getId().equals(cu.membershipId());
        boolean isRequester = w.getRequester().getId().equals(cu.membershipId());
        String manager = w.getManagerId() == null ? null
                : managerNames.getOrDefault(w.getManagerId(), names(List.of(w.getManagerId())).get(w.getManagerId()));
        return new SwapResponse(w.getId(), w.getStatus().name(), w.getRequester().getId(), name(w.getRequester()),
                w.getTarget().getId(), name(w.getTarget()),
                toShift(w.getRequesterShift(), zone, branchBySchedule), toShift(w.getTargetShift(), zone, branchBySchedule),
                w.getMessage(), w.getCreatedAt(), w.getPeerRespondedAt(), w.getManagerRespondedAt(), manager, w.getManagerComment(),
                isTarget && w.getStatus() == ShiftSwap.Status.PENDING_PEER,
                isRequester && w.getStatus().isOpen(),
                cu.isManager() && w.getStatus() == ShiftSwap.Status.PENDING_MANAGER);
    }

    private SwapShift toShift(Shift s, ZoneId zone, Map<Long, String> branchBySchedule) {
        String branch = branchBySchedule.computeIfAbsent(s.getScheduleId(),
                id -> schedules.findById(id).map(sc -> sc.getBranch().getName()).orElse(""));
        LocalTime start = null, end = null;
        boolean overnight = false;
        if (!s.isDayOff()) {
            ZonedDateTime zs = s.getStartsAt().atZone(zone), ze = s.getEndsAt().atZone(zone);
            start = zs.toLocalTime();
            end = ze.toLocalTime();
            overnight = ze.toLocalDate().isAfter(s.getWorkDate());
        }
        var t = s.getShiftType();
        return new SwapShift(s.getId(), s.getScheduleId(), branch, s.getWorkDate(), start, end, overnight, s.isDayOff(),
                t == null ? null : t.getName(), t == null ? null : t.getColor(),
                com.shiftmanager.scheduling.SplitTimes.local(s.getBreakStartsAt(), zone),
                com.shiftmanager.scheduling.SplitTimes.local(s.getBreakEndsAt(), zone));
    }
}
