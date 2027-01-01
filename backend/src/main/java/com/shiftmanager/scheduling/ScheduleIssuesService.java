package com.shiftmanager.scheduling;

import com.shiftmanager.common.security.CurrentUser;
import com.shiftmanager.employee.EmployeeProfile;
import com.shiftmanager.employee.EmployeeProfileRepository;
import com.shiftmanager.employee.Membership;
import com.shiftmanager.scheduling.SchedulingDtos.Issue;
import com.shiftmanager.scheduling.SchedulingDtos.Severity;
import com.shiftmanager.absence.Absence;
import com.shiftmanager.vacation.VacationRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * RF-03: detección de posibles errores de planificación. Las superposiciones se bloquean al guardar;
 * acá se informan situaciones válidas pero sospechosas. Mira también la semana anterior y posterior
 * al mes para no perder descansos cortos ni semanas partidas.
 */
@Service
public class ScheduleIssuesService {
    static final Duration MIN_REST = Duration.ofHours(12);
    static final int MAX_CONSECUTIVE_DAYS = 6;
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM");

    private final ShiftRepository shifts;
    private final EmployeeProfileRepository profiles;
    private final SchedulingSupport support;

    private final com.shiftmanager.vacation.VacationRequestRepository vacations;
    private final com.shiftmanager.absence.AbsenceRepository absences;

    public ScheduleIssuesService(ShiftRepository shifts, EmployeeProfileRepository profiles, SchedulingSupport support,
                                 com.shiftmanager.vacation.VacationRequestRepository vacations,
                                 com.shiftmanager.absence.AbsenceRepository absences) {
        this.absences = absences;
        this.vacations = vacations;
        this.shifts = shifts;
        this.profiles = profiles;
        this.support = support;
    }

    @Transactional(readOnly = true)
    public List<Issue> issues(CurrentUser cu, Long scheduleId) {
        return issues(support.schedule(cu, scheduleId), cu.companyId());
    }

    /** Alertas de un calendario ya resuelto de la empresa (página de alertas y panel de soporte). */
    @Transactional(readOnly = true)
    public List<Issue> issues(Schedule s, Long companyId) {
        return issues(List.of(s), companyId).get(s.getId());
    }

    /**
     * Alertas de varios calendarios de la empresa, por id de calendario. Turnos, fichas y vacaciones se leen una
     * sola vez para todos (Inicio y «Alertas» piden los de todas las sucursales).
     */
    @Transactional(readOnly = true)
    public Map<Long, List<Issue>> issues(Collection<Schedule> list, Long companyId) {
        if (list.isEmpty()) return Map.of();
        Map<Long, List<Shift>> ownBySchedule = shifts.findLiveBySchedules(list.stream().map(Schedule::getId).toList()).stream()
                .collect(Collectors.groupingBy(Shift::getScheduleId));
        Set<Long> people = ownBySchedule.values().stream().flatMap(List::stream).filter(x -> !x.isVacant())
                .map(x -> x.getMembership().getId()).collect(Collectors.toSet());
        List<Shift> everywhere = List.of();
        List<VacationRequest> approved = List.of();
        List<Absence> absent = List.of();
        if (!people.isEmpty()) {
            LocalDate from = list.stream().map(ScheduleIssuesService::windowStart).min(Comparator.naturalOrder()).orElseThrow();
            LocalDate to = list.stream().map(ScheduleIssuesService::windowEnd).max(Comparator.naturalOrder()).orElseThrow();
            everywhere = shifts.findLiveForMembers(companyId, people, from, to);
            approved = vacations.findApproved(people, from, to);
            absent = absences.findConfirmed(people, from, to);
        }
        ZoneId zone = support.zone(companyId);
        Map<Long, EmployeeProfile> profileByMember = profiles.findByCompanyId(companyId).stream()
                .collect(Collectors.toMap(p -> p.getMembership().getId(), Function.identity()));
        Map<Long, List<Issue>> out = new HashMap<>();
        for (Schedule s : list) {
            out.put(s.getId(), check(s, ownBySchedule.getOrDefault(s.getId(), List.of()), everywhere, approved, absent, profileByMember, zone));
        }
        return out;
    }

    /** Se mira también la semana anterior y la posterior al mes. */
    private static LocalDate windowStart(Schedule s) {
        return s.period().atDay(1).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusDays(1);
    }

    private static LocalDate windowEnd(Schedule s) {
        return s.period().atEndOfMonth().with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY));
    }

    /** Personas: se miran todos sus turnos (cualquier sucursal). Cobertura y vacantes: solo este calendario ({@code own}). */
    private static List<Issue> check(Schedule s, List<Shift> own, List<Shift> everywhere, List<VacationRequest> approved,
                                     List<Absence> absent, Map<Long, EmployeeProfile> profileByMember, ZoneId zone) {
        LocalDate first = s.period().atDay(1), last = s.period().atEndOfMonth();
        LocalDate from = windowStart(s), to = windowEnd(s);
        Set<Long> planned = own.stream().filter(x -> !x.isVacant()).map(x -> x.getMembership().getId()).collect(Collectors.toSet());
        List<Shift> all = everywhere.stream().filter(x -> planned.contains(x.getMembership().getId())
                && !x.getWorkDate().isBefore(from) && !x.getWorkDate().isAfter(to)).toList();

        List<Issue> out = new ArrayList<>();
        Map<Membership, List<Shift>> byEmployee = all.stream()
                .collect(Collectors.groupingBy(Shift::getMembership, LinkedHashMap::new, Collectors.toList()));

        byEmployee.forEach((m, list) -> {
            String who = m.getUser().getFirstName() + " " + m.getUser().getLastName();
            List<Shift> inMonth = list.stream().filter(x -> x.getScheduleId().equals(s.getId())).toList();
            if (inMonth.isEmpty()) return;

            if (!m.isActive()) {
                out.add(new Issue(Severity.ERROR, "INACTIVE_EMPLOYEE",
                        who + " está dado de baja y tiene turnos asignados.", m.getId(), inMonth.getFirst().getWorkDate()));
            }

            List<Shift> work = list.stream().filter(x -> !x.isDayOff())
                    .sorted(Comparator.comparing(Shift::getStartsAt)).toList();

            // Descanso entre turnos
            for (int i = 1; i < work.size(); i++) {
                Shift prev = work.get(i - 1), next = work.get(i);
                Duration rest = Duration.between(prev.getEndsAt(), next.getStartsAt());
                if (rest.compareTo(MIN_REST) < 0 && (next.getScheduleId().equals(s.getId()) || prev.getScheduleId().equals(s.getId()))
                        && s.contains(next.getWorkDate())) {
                    out.add(new Issue(Severity.WARNING, "SHORT_REST",
                            who + " descansa solo " + hours(rest) + " h antes del turno del " + next.getWorkDate().format(DAY) + ".",
                            m.getId(), next.getWorkDate()));
                }
            }

            // Días consecutivos trabajados
            TreeSet<LocalDate> days = work.stream().map(Shift::getWorkDate).collect(Collectors.toCollection(TreeSet::new));
            int streak = 0;
            LocalDate prevDay = null;
            for (LocalDate d : days) {
                streak = prevDay != null && prevDay.plusDays(1).equals(d) ? streak + 1 : 1;
                if (streak == MAX_CONSECUTIVE_DAYS + 1 && s.contains(d)) {
                    out.add(new Issue(Severity.WARNING, "TOO_MANY_DAYS",
                            who + " trabaja más de " + MAX_CONSECUTIVE_DAYS + " días seguidos (hasta el " + d.format(DAY) + ").",
                            m.getId(), d));
                }
                prevDay = d;
            }

            // Horas semanales contra lo pactado
            EmployeeProfile p = profileByMember.get(m.getId());
            BigDecimal limit = p == null ? null : p.getWeeklyHours();
            if (limit != null) {
                Map<LocalDate, Duration> perWeek = new TreeMap<>();
                work.forEach(x -> perWeek.merge(x.getWorkDate().with(DayOfWeek.MONDAY), x.duration(), Duration::plus));
                perWeek.forEach((monday, total) -> {
                    boolean touchesMonth = !monday.plusDays(6).isBefore(first) && !monday.isAfter(last);
                    if (touchesMonth && total.toMinutes() > limit.multiply(BigDecimal.valueOf(60)).longValue()) {
                        out.add(new Issue(Severity.WARNING, "WEEKLY_HOURS",
                                who + " tiene " + hours(total) + " h la semana del " + monday.format(DAY)
                                        + " (pactadas: " + limit.stripTrailingZeros().toPlainString() + " h).",
                                m.getId(), monday.isBefore(first) ? first : monday));
                    }
                });
            }
        });

        // Turnos vacantes
        own.stream().filter(Shift::isVacant).forEach(x -> out.add(new Issue(Severity.WARNING, "VACANT_SHIFT",
                "Turno vacante el " + x.getWorkDate().format(DAY) + " (" + x.timeLabel(zone) + ").", null, x.getWorkDate())));

        // Turnos de personas con vacaciones aprobadas ese día (p. ej. se aprobaron cuando ya tenían turnos)
        if (!planned.isEmpty()) {
            own.stream().filter(x -> !x.isVacant()).filter(x -> approved.stream().anyMatch(v ->
                            v.getMembership().getId().equals(x.getMembership().getId())
                            && !x.getWorkDate().isBefore(v.getStartsOn()) && !x.getWorkDate().isAfter(v.getEndsOn())))
                    .forEach(x -> out.add(new Issue(Severity.WARNING, "VACATION_SHIFT",
                            x.getMembership().getUser().getFirstName() + " " + x.getMembership().getUser().getLastName()
                                    + " está de vacaciones el " + x.getWorkDate().format(DAY) + " y tiene "
                                    + (x.isDayOff() ? "un franco" : "un turno (" + x.timeLabel(zone) + ")") + ".",
                            x.getMembership().getId(), x.getWorkDate())));
        }

        // Turnos desde hoy de alguien con una falta o licencia confirmada: hay que cubrirlos
        LocalDate now = LocalDate.now(zone);
        own.stream().filter(x -> !x.isVacant() && !x.isDayOff() && !x.getWorkDate().isBefore(now))
                .filter(x -> absent.stream().anyMatch(a -> a.getMembership().getId().equals(x.getMembership().getId()) && a.covers(x.getWorkDate())))
                .forEach(x -> out.add(new Issue(Severity.WARNING, "ABSENCE_SHIFT",
                        x.getMembership().getUser().getFirstName() + " " + x.getMembership().getUser().getLastName()
                                + " está ausente el " + x.getWorkDate().format(DAY) + " y tiene un turno (" + x.timeLabel(zone) + ").",
                        x.getMembership().getId(), x.getWorkDate())));

        // Turnos desde hoy fuera del horario de apertura (estaban cargados cuando se definió o cambió el horario)
        var opening = s.getBranch().effectiveOpening();
        if (opening != null) {
            own.stream().filter(x -> !x.isDayOff() && !x.getWorkDate().isBefore(now))
                    .filter(x -> !SchedulingSupport.withinOpening(opening, zone, x.getStartsAt(), x.getBreakStartsAt(), x.getBreakEndsAt(), x.getEndsAt()))
                    .forEach(x -> out.add(new Issue(Severity.WARNING, "OUT_OF_HOURS",
                            (x.isVacant() ? "La vacante" : "El turno de " + x.getMembership().getUser().getFirstName() + " "
                                    + x.getMembership().getUser().getLastName())
                                    + " del " + x.getWorkDate().format(DAY) + " (" + x.timeLabel(zone) + ") queda fuera del horario del local: "
                                    + opening.describe(x.getWorkDate()) + ".",
                            x.isVacant() ? null : x.getMembership().getId(), x.getWorkDate())));
        }

        // Franjas con menos gente que el mínimo de la sucursal, desde hoy
        out.addAll(understaffed(s, own, zone, now));

        // Días sin nadie trabajando en la sucursal, desde hoy: los que ya pasaron no se pueden cubrir y solo tapan el resto
        Set<LocalDate> covered = own.stream().filter(x -> !x.isDayOff() && !x.isVacant()).map(Shift::getWorkDate).collect(Collectors.toSet());
        LocalDate today = LocalDate.now(zone);
        if (!own.isEmpty()) {
            for (LocalDate d = first.isBefore(today) ? today : first; !d.isAfter(last); d = d.plusDays(1)) {
                if (!covered.contains(d) && (opening == null || opening.on(d) != null)) { // cerrado: no hace falta nadie
                    out.add(new Issue(Severity.INFO, "NO_COVERAGE", "El " + d.format(DAY) + " no tiene personal asignado.", null, d));
                }
            }
        }

        out.sort(Comparator.comparing(Issue::severity).thenComparing(Issue::date, Comparator.nullsLast(Comparator.naturalOrder())));
        return out;
    }

    private static final String[] WEEKDAYS = {"lu", "ma", "mi", "ju", "vi", "sá", "do"};
    private static final DateTimeFormatter HM = DateTimeFormatter.ofPattern("HH:mm");

    /** Tramo trabajado (un turno cortado aporta dos: la pausa no cuenta como presencia). */
    private record Piece(Instant from, Instant to, Membership who) {}

    /**
     * Franjas en las que hay alguien trabajando pero menos personas que el mínimo de la sucursal
     * ({@code branches.min_staff}). Con una sola avisa {@code ALONE} (p. ej. «abre sola de 9 a 13»); con dos o más,
     * {@code UNDERSTAFFED}. Recorre las entradas y salidas de todos los turnos asignados del calendario. Las vacantes
     * no cuentan: todavía no hay nadie asignado. Los días que ya pasaron no se avisan: no se pueden corregir.
     */
    static List<Issue> understaffed(Schedule s, List<Shift> own, ZoneId zone, LocalDate today) {
        int min = s.getBranch().getMinStaff();
        if (min <= 1) return List.of();
        List<Piece> pieces = new ArrayList<>();
        for (Shift x : own) {
            if (x.isVacant() || x.isDayOff()) continue;
            for (int seg = 1; seg <= x.segments(); seg++) pieces.add(new Piece(x.segmentStart(seg), x.segmentEnd(seg), x.getMembership()));
        }
        // +1 al entrar, -1 al salir; los cambios del mismo instante se aplican juntos (un relevo exacto no cuenta como compañía)
        TreeMap<Instant, List<Map.Entry<Membership, Integer>>> events = new TreeMap<>();
        for (Piece p : pieces) {
            events.computeIfAbsent(p.from(), k -> new ArrayList<>()).add(Map.entry(p.who(), 1));
            events.computeIfAbsent(p.to(), k -> new ArrayList<>()).add(Map.entry(p.who(), -1));
        }
        List<Issue> out = new ArrayList<>();
        Map<Membership, Integer> present = new HashMap<>();
        Object current = null; // la persona que está sola, o cuántas hay
        Instant since = null;
        for (var e : events.entrySet()) {
            for (var change : e.getValue()) present.merge(change.getKey(), change.getValue(), Integer::sum);
            present.values().removeIf(n -> n <= 0);
            Object now = present.isEmpty() || present.size() >= min ? null
                    : present.size() == 1 ? present.keySet().iterator().next() : (Object) present.size();
            if (current != null && !current.equals(now)) {
                report(out, s, zone, today, min, current, since, e.getKey());
                current = null;
            }
            if (now != null && current == null) {
                current = now;
                since = e.getKey();
            }
        }
        return out;
    }

    private static void report(List<Issue> out, Schedule s, ZoneId zone, LocalDate today, int min, Object present,
                               Instant from, Instant to) {
        if (!to.isAfter(from)) return;
        ZonedDateTime a = from.atZone(zone), b = to.atZone(zone);
        LocalDate day = a.toLocalDate();
        if (!s.contains(day) || day.isBefore(today)) return;
        String until = b.toLocalTime().format(HM) + (b.toLocalDate().isAfter(day) ? " del día siguiente" : "");
        String when = "el " + WEEKDAYS[day.getDayOfWeek().getValue() - 1] + " " + day.format(DAY) + " de " + a.toLocalTime().format(HM) + " a " + until;
        if (present instanceof Membership who) {
            String name = who.getUser().getFirstName() + " " + who.getUser().getLastName();
            out.add(new Issue(Severity.WARNING, "ALONE", name + " trabaja sin compañeros " + when
                    + (min == 2 ? " (es la única persona en la sucursal)." : " (tienen que ser " + min + ")."), who.getId(), day));
        } else {
            out.add(new Issue(Severity.WARNING, "UNDERSTAFFED", "Hay " + present + " personas " + when + " (tienen que ser " + min + ").", null, day));
        }
    }

    private static String hours(Duration d) {
        long min = d.toMinutes();
        return min % 60 == 0 ? String.valueOf(min / 60) : String.format(Locale.ROOT, "%.1f", min / 60.0);
    }
}
