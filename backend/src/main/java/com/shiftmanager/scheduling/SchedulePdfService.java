package com.shiftmanager.scheduling;

import com.lowagie.text.Chunk;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.PdfPTable;
import com.shiftmanager.common.pdf.PdfKit;
import com.shiftmanager.common.pdf.PdfKit.PdfFile;
import com.shiftmanager.common.security.CurrentUser;
import com.shiftmanager.scheduling.SchedulingDtos.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.awt.Color;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.*;

import static com.shiftmanager.common.pdf.PdfKit.*;

/** Calendario mensual imprimible: grilla empleados × días en A4 apaisado, con vacantes, cobertura y leyenda. */
@Service
public class SchedulePdfService {
    private static final Locale ES = Locale.of("es");
    private static final DateTimeFormatter HM = DateTimeFormatter.ofPattern("HH:mm");

    private final ScheduleService schedules;

    public SchedulePdfService(ScheduleService schedules) {
        this.schedules = schedules;
    }

    @Transactional(readOnly = true)
    public PdfFile export(CurrentUser cu, Long scheduleId) {
        ScheduleDetail d = schedules.detail(cu, scheduleId);
        YearMonth period = YearMonth.of(d.schedule().year(), d.schedule().month());
        String title = d.schedule().branchName() + " — " + SchedulingSupport.monthLabel(period);
        String subtitle = d.schedule().status() == Schedule.Status.DRAFT ? "Borrador (sin publicar)"
                : "Publicado · versión " + d.schedule().currentVersion();
        Map<Long, ShiftTypeResponse> types = new HashMap<>();
        d.shiftTypes().forEach(t -> types.put(t.id(), t));

        byte[] pdf = PdfKit.render(true, title, subtitle, ZoneId.of(d.timeZone()), doc -> {
            doc.add(grid(d, period, types));
            doc.add(legend(d, types));
        });
        return new PdfFile("horario-" + slug(d.schedule().branchName()) + "-" + period + ".pdf", pdf);
    }

    private PdfPTable grid(ScheduleDetail d, YearMonth period, Map<Long, ShiftTypeResponse> types) {
        int days = period.lengthOfMonth();
        float[] widths = new float[days + 2];
        widths[0] = 5.5f;
        Arrays.fill(widths, 1, days + 1, 1f);
        widths[days + 1] = 1.4f;
        PdfPTable t = PdfKit.table(widths);
        t.setHeaderRows(1);
        Font head = font(6, true, Color.BLACK), body = font(5.5f, false, Color.BLACK), name = font(6.5f, false, Color.BLACK);

        t.addCell(cell("Empleado", font(7, true, Color.BLACK), HEADER_BG, Element.ALIGN_LEFT));
        for (int i = 1; i <= days; i++) {
            LocalDate date = period.atDay(i);
            String wd = date.getDayOfWeek().getDisplayName(TextStyle.SHORT, ES).substring(0, 2);
            t.addCell(cell(wd + "\n" + i, head, weekend(date) ? WEEKEND_BG : HEADER_BG, Element.ALIGN_CENTER));
        }
        t.addCell(cell("Hs", head, HEADER_BG, Element.ALIGN_CENTER));

        Map<String, List<ShiftResponse>> byCell = new HashMap<>();
        d.shifts().forEach(s -> byCell.computeIfAbsent(s.membershipId() + "|" + s.workDate(), k -> new ArrayList<>()).add(s));
        for (PlanEmployee e : d.employees()) {
            t.addCell(cell(e.lastName() + ", " + e.firstName() + (e.floater() ? " (franquero)" : ""), name, null, Element.ALIGN_LEFT));
            double total = 0;
            for (int i = 1; i <= days; i++) {
                List<ShiftResponse> list = byCell.getOrDefault(e.membershipId() + "|" + period.atDay(i), List.of());
                total += list.stream().filter(s -> !s.dayOff()).mapToDouble(ShiftResponse::hours).sum();
                t.addCell(cell(text(list), body, list.isEmpty() ? null : color(list.getFirst(), types), Element.ALIGN_CENTER));
            }
            t.addCell(cell(num(total), font(6, true, Color.BLACK), null, Element.ALIGN_CENTER));
        }

        Map<LocalDate, List<ShiftResponse>> vacants = new TreeMap<>();
        d.shifts().stream().filter(s -> s.membershipId() == null)
                .forEach(s -> vacants.computeIfAbsent(s.workDate(), k -> new ArrayList<>()).add(s));
        int lanes = vacants.values().stream().mapToInt(List::size).max().orElse(0);
        for (int lane = 0; lane < lanes; lane++) {
            t.addCell(cell("Vacante", font(6.5f, true, Color.BLACK), VACANT_BG, Element.ALIGN_LEFT));
            for (int i = 1; i <= days; i++) {
                List<ShiftResponse> list = vacants.getOrDefault(period.atDay(i), List.of());
                boolean has = lane < list.size();
                t.addCell(cell(has ? text(List.of(list.get(lane))) : "", body, has ? VACANT_BG : null, Element.ALIGN_CENTER));
            }
            t.addCell(cell("", body, null, Element.ALIGN_CENTER));
        }

        t.addCell(cell("Personas trabajando", font(6.5f, true, Color.BLACK), HEADER_BG, Element.ALIGN_LEFT));
        for (int i = 1; i <= days; i++) {
            LocalDate date = period.atDay(i);
            long people = d.shifts().stream().filter(s -> s.workDate().equals(date) && !s.dayOff() && s.membershipId() != null)
                    .map(ShiftResponse::membershipId).distinct().count();
            t.addCell(cell(String.valueOf(people), head, people == 0 ? WARN_BG : HEADER_BG, Element.ALIGN_CENTER));
        }
        t.addCell(cell("", head, HEADER_BG, Element.ALIGN_CENTER));
        return t;
    }

    private Paragraph legend(ScheduleDetail d, Map<Long, ShiftTypeResponse> types) {
        Paragraph p = new Paragraph();
        p.setLeading(11);
        Font f = font(7, false, Color.BLACK);
        Set<Long> used = new HashSet<>();
        d.shifts().forEach(s -> { if (s.shiftTypeId() != null) used.add(s.shiftTypeId()); });
        for (ShiftTypeResponse t : d.shiftTypes()) {
            if (!used.contains(t.id()) || t.dayOff()) continue;
            Chunk box = new Chunk("    ", f);
            box.setBackground(lighten(t.color()));
            p.add(box);
            String hours = t.defaultStart() == null ? "" : " " + t.defaultStart().format(HM) + "–" + t.defaultEnd().format(HM);
            p.add(new Phrase(" " + t.name() + hours + "     ", f));
        }
        p.add(new Phrase("F = franco · * = termina al día siguiente · Hs = horas programadas del mes", font(7, false, MUTED)));
        return p;
    }

    private static String text(List<ShiftResponse> list) {
        StringJoiner j = new StringJoiner("\n");
        for (ShiftResponse s : list) {
            j.add(s.dayOff() ? "F" : s.breakStart() != null
                    ? s.startTime().format(HM) + "-" + s.breakStart().format(HM) + "\n" + s.breakEnd().format(HM) + "-" + s.endTime().format(HM) + (s.overnight() ? "*" : "")
                    : s.startTime().format(HM) + "\n" + s.endTime().format(HM) + (s.overnight() ? "*" : ""));
        }
        return j.toString();
    }

    private static Color color(ShiftResponse s, Map<Long, ShiftTypeResponse> types) {
        ShiftTypeResponse t = s.shiftTypeId() == null ? null : types.get(s.shiftTypeId());
        if (s.dayOff()) return HEADER_BG;
        return t == null ? new Color(0xf1, 0xf5, 0xf9) : lighten(t.color());
    }

    private static boolean weekend(LocalDate d) {
        return d.getDayOfWeek().getValue() >= 6;
    }
}
