package com.shiftmanager.statistics;

import com.shiftmanager.audit.AuditService;
import com.shiftmanager.branch.Branch;
import com.shiftmanager.branch.BranchService;
import com.shiftmanager.common.error.InvalidRequestException;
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
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Importación de fichajes desde un CSV exportado por un reloj o planilla (email, fecha, entrada, salida[, nota]).
 * Cada fila se asocia al turno publicado de esa persona en esa fecha que se superpone con la franja; si no hay, queda
 * como horas sin turno. Las filas con errores (persona desconocida, superposición con horas ya registradas…) se informan
 * y se omiten: volver a importar el mismo archivo no duplica registros.
 */
@Service
public class WorkRecordImportService {
    static final int MAX_ROWS = 5000;
    private static final DateTimeFormatter DMY = DateTimeFormatter.ofPattern("d/M/uuuu");
    private static final DateTimeFormatter HM = DateTimeFormatter.ofPattern("H:mm");

    private final WorkRecordRepository repo;
    private final ShiftRepository shifts;
    private final ScheduleRepository schedules;
    private final MembershipRepository memberships;
    private final BranchService branches;
    private final SchedulingSupport support;
    private final AuditService audit;

    public WorkRecordImportService(WorkRecordRepository repo, ShiftRepository shifts, ScheduleRepository schedules,
                                   MembershipRepository memberships, BranchService branches, SchedulingSupport support,
                                   AuditService audit) {
        this.repo = repo;
        this.shifts = shifts;
        this.schedules = schedules;
        this.memberships = memberships;
        this.branches = branches;
        this.support = support;
        this.audit = audit;
    }

    private record Row(int line, Membership member, LocalDate date, LocalRange range, String notes) {}

    @Transactional
    public ImportResult importCsv(CurrentUser cu, ImportRequest req) {
        ZoneId zone = support.zone(cu.companyId());
        LocalDate today = LocalDate.now(zone);
        List<String> lines = req.content().lines().toList();
        int headerAt = firstNonBlank(lines);
        if (headerAt < 0) throw new InvalidRequestException("El archivo está vacío.");
        char sep = lines.get(headerAt).indexOf(';') >= 0 ? ';' : ',';
        Map<String, Integer> col = header(lines.get(headerAt), sep);
        if (lines.size() - headerAt - 1 > MAX_ROWS) throw new InvalidRequestException("El archivo supera las " + MAX_ROWS + " filas.");

        Map<String, Membership> byEmail = memberships.findByCompany(cu.companyId()).stream()
                .collect(Collectors.toMap(m -> m.getUser().getEmail().toLowerCase(Locale.ROOT), m -> m, (a, b) -> a));
        List<ImportError> errors = new ArrayList<>();
        List<Row> rows = new ArrayList<>();
        for (int i = headerAt + 1; i < lines.size(); i++) {
            String raw = lines.get(i);
            if (raw.isBlank()) continue;
            int line = i + 1;
            try {
                String[] f = split(raw, sep);
                String email = cell(f, col.get("email")).toLowerCase(Locale.ROOT);
                Membership m = byEmail.get(email);
                if (m == null) throw new InvalidRequestException("No hay nadie con el correo «" + email + "» en la empresa.");
                LocalDate date = date(cell(f, col.get("fecha")));
                if (date.isAfter(today)) throw new InvalidRequestException("La fecha es futura.");
                LocalRange range = LocalRange.of(date, time(cell(f, col.get("entrada"))), time(cell(f, col.get("salida"))), zone);
                String notes = col.containsKey("nota") ? WorkRecordService.blankToNull(cell(f, col.get("nota"))) : null;
                if (notes != null && notes.length() > 500) notes = notes.substring(0, 500);
                rows.add(new Row(line, m, date, range, notes));
            } catch (InvalidRequestException e) {
                errors.add(new ImportError(line, e.getMessage()));
            }
        }

        // Turnos publicados del período, por persona y fecha
        Map<String, List<Shift>> shiftsOf = new HashMap<>();
        Map<Long, Branch> branchOfSchedule = new HashMap<>();
        if (!rows.isEmpty()) {
            LocalDate min = rows.stream().map(Row::date).min(Comparator.naturalOrder()).orElseThrow();
            LocalDate max = rows.stream().map(Row::date).max(Comparator.naturalOrder()).orElseThrow();
            List<Shift> published = shifts.findForCalendar(cu.companyId(), min, max, true, null, null).stream().filter(s -> !s.isDayOff()).toList();
            published.forEach(s -> shiftsOf.computeIfAbsent(key(s.getMembership().getId(), s.getWorkDate()), k -> new ArrayList<>()).add(s));
            schedules.findAllById(published.stream().map(Shift::getScheduleId).collect(Collectors.toSet()))
                    .forEach(sc -> branchOfSchedule.put(sc.getId(), sc.getBranch()));
        }

        // Siempre en el mismo orden, para que dos importaciones no se traben entre sí
        rows.stream().map(r -> r.member().getId()).distinct().sorted().forEach(memberships::lock);
        int created = 0, linked = 0;
        Set<String> usedShifts = new HashSet<>(); // "turno:tramo"
        List<WorkRecord> saved = new ArrayList<>();
        for (Row r : rows) {
            Membership m = r.member();
            if (repo.overlaps(m.getId(), r.range().start(), r.range().end(), null)) {
                errors.add(new ImportError(r.line(), WorkRecordService.name(m) + " ya tiene horas registradas en esa franja."));
                continue;
            }
            // Turno del día que se superpone y tramo libre (un horario cortado admite una fila por tramo)
            Shift s = null;
            int seg = 0;
            for (Shift x : shiftsOf.getOrDefault(key(m.getId(), r.date()), List.of())) {
                if (!x.getStartsAt().isBefore(r.range().end()) || !x.getEndsAt().isAfter(r.range().start())) continue;
                int free = WorkRecordService.segmentFor(x, r.range().start(), r.range().end(),
                        k -> usedShifts.contains(x.getId() + ":" + k) || repo.existsByShiftIdAndSegment(x.getId(), k));
                if (free > 0) { s = x; seg = free; break; }
            }
            Branch b = s != null ? branchOfSchedule.get(s.getScheduleId()) : branches.branchOn(m.getId(), r.date());
            WorkRecord w = new WorkRecord(m, b, s, seg, r.date(), r.range().start(), r.range().end(), r.notes(), cu.userId(), WorkRecord.Source.IMPORT);
            repo.saveAndFlush(w);
            saved.add(w);
            created++;
            if (s != null) {
                usedShifts.add(s.getId() + ":" + seg);
                linked++;
            }
        }
        errors.sort(Comparator.comparingInt(ImportError::line));
        if (created > 0) {
            Map<String, Object> d = new LinkedHashMap<>();
            d.put("created", created);
            d.put("linked", linked);
            d.put("errors", errors.size());
            d.put("from", saved.stream().map(WorkRecord::getWorkDate).min(Comparator.naturalOrder()).orElseThrow().toString());
            d.put("to", saved.stream().map(WorkRecord::getWorkDate).max(Comparator.naturalOrder()).orElseThrow().toString());
            audit.record(cu.companyId(), cu.userId(), "WORK_RECORDS_IMPORTED", WorkRecordService.ENTITY, null, d);
        }
        return new ImportResult(created, linked, errors);
    }

    // ------------------------------------------------------------------ lectura del CSV

    private static int firstNonBlank(List<String> lines) {
        for (int i = 0; i < lines.size(); i++) if (!lines.get(i).isBlank()) return i;
        return -1;
    }

    private static Map<String, Integer> header(String line, char sep) {
        String[] names = split(line.replace("﻿", ""), sep);
        Map<String, Integer> col = new HashMap<>();
        for (int i = 0; i < names.length; i++) {
            String n = names[i].trim().toLowerCase(Locale.ROOT).replace("correo", "email").replace("e-mail", "email");
            col.putIfAbsent(n, i);
        }
        for (String need : List.of("email", "fecha", "entrada", "salida")) {
            if (!col.containsKey(need)) {
                throw new InvalidRequestException("Falta la columna «" + need + "». El encabezado debe ser: email, fecha, entrada, salida (y opcionalmente nota).");
            }
        }
        return col;
    }

    /** Separa una línea respetando comillas dobles ("" dentro de comillas = comilla literal). */
    static String[] split(String line, char sep) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (quoted) {
                if (c == '"' && i + 1 < line.length() && line.charAt(i + 1) == '"') { cur.append('"'); i++; }
                else if (c == '"') quoted = false;
                else cur.append(c);
            } else if (c == '"') quoted = true;
            else if (c == sep) { out.add(cur.toString()); cur.setLength(0); }
            else cur.append(c);
        }
        out.add(cur.toString());
        return out.toArray(String[]::new);
    }

    private static String cell(String[] f, int i) {
        return i < f.length ? f[i].trim() : "";
    }

    private static LocalDate date(String v) {
        try {
            return v.contains("/") ? LocalDate.parse(v, DMY) : LocalDate.parse(v);
        } catch (DateTimeParseException e) {
            throw new InvalidRequestException("Fecha inválida «" + v + "» (usá AAAA-MM-DD o DD/MM/AAAA).");
        }
    }

    private static LocalTime time(String v) {
        try {
            String[] p = v.split(":");
            return LocalTime.parse(p.length > 2 ? p[0] + ":" + p[1] : v, HM); // admite HH:MM:SS
        } catch (DateTimeParseException e) {
            throw new InvalidRequestException("Hora inválida «" + v + "» (usá HH:MM).");
        }
    }

    private static String key(Long membershipId, LocalDate date) {
        return membershipId + "|" + date;
    }
}
