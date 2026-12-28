package com.shiftmanager.statistics;

import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.Paragraph;
import com.lowagie.text.pdf.PdfPTable;
import com.shiftmanager.common.pdf.PdfKit;
import com.shiftmanager.common.pdf.PdfKit.PdfFile;
import com.shiftmanager.common.security.CurrentUser;
import com.shiftmanager.scheduling.SchedulingSupport;
import com.shiftmanager.statistics.StatisticsService.*;
import com.shiftmanager.statistics.WorkRecordDtos.SheetRow;
import com.shiftmanager.statistics.WorkRecordDtos.WorkSheet;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.awt.Color;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.*;
import java.util.stream.Collectors;

import static com.shiftmanager.common.pdf.PdfKit.*;

/**
 * Informes de horas en PDF: el mensual de la empresa (o de una sucursal) y el individual de una persona, con horas
 * programadas, registradas y extras, y los desvíos de los fichajes (llegadas tarde y salidas anticipadas).
 */
@Service
public class StatisticsPdfService {
    private static final Locale ES = Locale.of("es");
    private static final DateTimeFormatter DM = DateTimeFormatter.ofPattern("dd/MM");
    private static final String NOTE = "Programadas: calendarios publicados. Registradas: fichajes, importaciones y carga del encargado. "
            + "La diferencia compara lo registrado con lo programado hasta hoy; las extras son solo las aprobadas.";

    private final StatisticsService stats;
    private final WorkRecordService records;
    private final SchedulingSupport support;

    public StatisticsPdfService(StatisticsService stats, WorkRecordService records, SchedulingSupport support) {
        this.stats = stats;
        this.records = records;
        this.support = support;
    }

    /** Llegadas tarde y salidas anticipadas (más allá de la tolerancia) por persona en el mes. */
    private record Deviations(int late, int early) {}

    @Transactional(readOnly = true)
    public PdfFile company(CurrentUser cu, YearMonth period, Long branchId) {
        CompanyStats s = stats.company(cu, period, branchId);
        WorkSheet sheet = records.sheet(cu, period.atDay(1), period.atEndOfMonth(), branchId, null);
        Map<Long, Deviations> dev = deviations(sheet.rows());
        String scope = s.branchName() == null ? "Todas las sucursales" : s.branchName();
        ZoneId zone = support.zone(cu.companyId());

        byte[] pdf = PdfKit.render(true, "Informe mensual de horas — " + s.periodLabel(), scope + " · " + NOTE, zone, doc -> {
            Font f = font(7.5f, false, Color.BLACK), b = font(7.5f, true, Color.BLACK);
            PdfPTable t = PdfKit.table(5.2f, 3f, 1.6f, 1.6f, 1.8f, 1.6f, 1.6f, 1.4f, 1.2f, 1.4f, 1.2f, 1.4f);
            header(t, 7, "Empleado", "Sucursal", "Esperadas", "Programadas", "Prog. a la fecha", "Registradas", "Diferencia",
                    "Extras", "Turnos", "Sin registrar", "Tarde", "Salidas antic.");
            for (EmployeeRow e : s.employees()) {
                Deviations d = dev.getOrDefault(e.membershipId(), new Deviations(0, 0));
                t.addCell(cell(e.name() + (e.active() ? "" : " (baja)") + (e.floater() ? " · franquero" : ""), f, null, Element.ALIGN_LEFT));
                t.addCell(cell(e.branchName(), f, null, Element.ALIGN_LEFT));
                t.addCell(cell(e.expectedHours() == null ? "—" : num(e.expectedHours()), f, null, Element.ALIGN_RIGHT));
                summaryCells(t, e.summary(), f, d);
            }
            Deviations all = new Deviations(dev.values().stream().mapToInt(Deviations::late).sum(), dev.values().stream().mapToInt(Deviations::early).sum());
            t.addCell(cell("Total", b, HEADER_BG, Element.ALIGN_LEFT));
            t.addCell(cell(s.employeeCount() + " personas", b, HEADER_BG, Element.ALIGN_LEFT));
            t.addCell(cell("", b, HEADER_BG, Element.ALIGN_RIGHT));
            summaryCells(t, s.totals(), b, all);
            doc.add(t);

            if (!s.types().isEmpty()) {
                doc.add(section("Distribución por tipo de turno"));
                PdfPTable ty = PdfKit.table(4, 1.5f, 1.5f);
                ty.setWidthPercentage(45);
                ty.setHorizontalAlignment(Element.ALIGN_LEFT);
                header(ty, 7, "Tipo de turno", "Turnos", "Horas");
                for (TypeRow r : s.types()) {
                    ty.addCell(cell(r.name(), f, lighten(r.color()), Element.ALIGN_LEFT));
                    ty.addCell(cell(String.valueOf(r.shifts()), f, null, Element.ALIGN_RIGHT));
                    ty.addCell(cell(num(r.hours()), f, null, Element.ALIGN_RIGHT));
                }
                ty.addCell(cell("Francos", f, null, Element.ALIGN_LEFT));
                ty.addCell(cell(String.valueOf(s.totals().daysOff()), f, null, Element.ALIGN_RIGHT));
                ty.addCell(cell("", f, null, Element.ALIGN_RIGHT));
                doc.add(ty);
            }
            if (s.branches().size() > 1) {
                doc.add(section("Por sucursal"));
                PdfPTable br = PdfKit.table(4, 1.6f, 1.6f, 1.4f, 1.2f, 1.2f);
                br.setWidthPercentage(60);
                br.setHorizontalAlignment(Element.ALIGN_LEFT);
                header(br, 7, "Sucursal", "Programadas", "Registradas", "Extras", "Turnos", "Francos");
                for (BranchRow r : s.branches()) {
                    br.addCell(cell(r.name(), f, null, Element.ALIGN_LEFT));
                    for (String v : List.of(num(r.scheduledHours()), num(r.workedHours()), num(r.overtimeHours()),
                            String.valueOf(r.shifts()), String.valueOf(r.daysOff()))) {
                        br.addCell(cell(v, f, null, Element.ALIGN_RIGHT));
                    }
                }
                doc.add(br);
            }
        });
        String slug = s.branchName() == null ? "empresa" : slug(s.branchName());
        return new PdfFile("informe-" + slug + "-" + period + ".pdf", pdf);
    }

    @Transactional(readOnly = true)
    public PdfFile individual(CurrentUser cu, Long membershipId, YearMonth period) {
        IndividualStats s = stats.individual(cu, membershipId, period);
        WorkSheet sheet = records.sheet(cu, period.atDay(1), period.atEndOfMonth(), null, membershipId);
        Map<LocalDate, List<String>> notes = new HashMap<>();
        int tol = sheet.totals().toleranceMinutes();
        for (SheetRow r : sheet.rows()) {
            List<String> n = notes.computeIfAbsent(r.workDate(), k -> new ArrayList<>());
            if (r.attendance().status().equals("ABSENT")) n.add("ausente");
            else if (r.record() == null) n.add("sin registro");
            else if (r.record().open()) n.add("fichaje sin salida");
            if (r.attendance().lateMinutes() > tol) n.add("tarde " + r.attendance().lateMinutes() + " min");
            if (r.attendance().earlyLeaveMinutes() > tol) n.add("salió " + r.attendance().earlyLeaveMinutes() + " min antes");
        }
        Deviations d = deviations(sheet.rows()).getOrDefault(membershipId, new Deviations(0, 0));
        String sub = (s.branchName() == null ? "" : s.branchName() + " · ") + (s.floater() ? "Franquero · " : "") + NOTE;

        byte[] pdf = PdfKit.render(false, s.name() + " — " + s.periodLabel(), sub, support.zone(cu.companyId()), doc -> {
            Font f = font(8, false, Color.BLACK), b = font(8, true, Color.BLACK);
            Summary m = s.summary();
            PdfPTable k = PdfKit.table(1, 1, 1, 1, 1, 1);
            k.setHeaderRows(0);
            String[][] kv = {
                    {"Programadas", num(m.scheduledHours()) + " h"}, {"Registradas", num(m.workedHours()) + " h"},
                    {"Diferencia a hoy", signed(m.differenceHours()) + " h"}, {"Extras aprobadas", num(m.overtimeHours()) + " h"},
                    {"Esperadas", s.expectedHours() == null ? "—" : num(s.expectedHours()) + " h"},
                    {"Extras pendientes", num(s.pendingOvertimeHours()) + " h"},
                    {"Turnos", String.valueOf(m.shifts())}, {"Días trabajados", String.valueOf(m.workedDays())},
                    {"Francos", String.valueOf(m.daysOff())}, {"Sin registrar / ausente", m.unrecordedShifts() + " / " + m.absentShifts()},
                    {"Llegadas tarde", String.valueOf(d.late())}, {"Salidas anticipadas", String.valueOf(d.early())}};
            for (String[] p : kv) {
                k.addCell(cell(p[0], font(7, false, MUTED), HEADER_BG, Element.ALIGN_LEFT));
                k.addCell(cell(p[1], b, null, Element.ALIGN_RIGHT));
            }
            doc.add(k);

            doc.add(section("Detalle por día"));
            PdfPTable t = PdfKit.table(1.6f, 2.6f, 3f, 1.4f, 1.4f, 1.2f, 4f);
            header(t, 7.5f, "Día", "Sucursal", "Programado", "Prog. (h)", "Registr. (h)", "Extras", "Observaciones");
            for (DayRow r : s.days()) {
                boolean empty = r.label() == null && r.workedHours() == 0 && r.overtimeHours() == 0;
                if (empty) continue;
                List<String> n = notes.getOrDefault(r.date(), List.of());
                Color bg = n.isEmpty() ? null : WARN_BG;
                t.addCell(cell(r.date().getDayOfWeek().getDisplayName(TextStyle.SHORT, ES) + " " + r.date().format(DM), f, null, Element.ALIGN_LEFT));
                t.addCell(cell(r.branchName(), f, null, Element.ALIGN_LEFT));
                t.addCell(cell(r.label(), f, null, Element.ALIGN_LEFT));
                t.addCell(cell(r.dayOff() ? "" : num(r.scheduledHours()), f, null, Element.ALIGN_RIGHT));
                t.addCell(cell(r.workedHours() == 0 ? "" : num(r.workedHours()), f, null, Element.ALIGN_RIGHT));
                t.addCell(cell(r.overtimeHours() == 0 ? "" : num(r.overtimeHours()), f, null, Element.ALIGN_RIGHT));
                t.addCell(cell(String.join(" · ", n), f, bg, Element.ALIGN_LEFT));
            }
            doc.add(t);

            Paragraph sign = new Paragraph("\n\n____________________________                    ____________________________\n"
                    + "Firma del empleado                                                     Firma del encargado", font(8, false, MUTED));
            sign.setSpacingBefore(18);
            doc.add(sign);
        });
        return new PdfFile("horas-" + slug(s.name()) + "-" + period + ".pdf", pdf);
    }

    private static void summaryCells(PdfPTable t, Summary m, Font f, Deviations d) {
        for (String v : List.of(num(m.scheduledHours()), num(m.scheduledHoursToDate()), num(m.workedHours()), signed(m.differenceHours()),
                num(m.overtimeHours()), String.valueOf(m.shifts()), String.valueOf(m.unrecordedShifts()),
                String.valueOf(d.late()), String.valueOf(d.early()))) {
            t.addCell(cell(v, f, null, Element.ALIGN_RIGHT));
        }
    }

    private static Map<Long, Deviations> deviations(List<SheetRow> rows) {
        int tol = WorkRecordService.TOLERANCE_MINUTES;
        return rows.stream().collect(Collectors.groupingBy(SheetRow::membershipId, Collectors.collectingAndThen(Collectors.toList(), l ->
                new Deviations((int) l.stream().filter(r -> r.attendance().lateMinutes() > tol).count(),
                        (int) l.stream().filter(r -> r.attendance().earlyLeaveMinutes() > tol).count()))));
    }
}
