package com.shiftmanager.scheduling;

import com.shiftmanager.common.security.CurrentUser;
import com.shiftmanager.scheduling.SchedulingDtos.*;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.*;

/** Exporta un calendario a Excel: hoja "Grilla" (empleados × días) y hoja "Turnos" (detalle). */
@Service
public class ScheduleExportService {
    private static final Locale ES = Locale.of("es");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter HM = DateTimeFormatter.ofPattern("HH:mm");

    private final ScheduleService schedules;

    public ScheduleExportService(ScheduleService schedules) {
        this.schedules = schedules;
    }

    public record ExportFile(String fileName, byte[] content) {}

    @Transactional(readOnly = true)
    public ExportFile export(CurrentUser cu, Long scheduleId) {
        ScheduleDetail d = schedules.detail(cu, scheduleId);
        YearMonth period = YearMonth.of(d.schedule().year(), d.schedule().month());
        String title = d.schedule().branchName() + " — " + SchedulingSupport.monthLabel(period)
                + (d.schedule().status() == Schedule.Status.DRAFT ? " (borrador)" : " (versión " + d.schedule().currentVersion() + ")");
        Map<Long, ShiftTypeResponse> types = new HashMap<>();
        d.shiftTypes().forEach(t -> types.put(t.id(), t));

        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Styles st = new Styles(wb);
            grid(wb, st, d, period, title, types);
            detail(wb, st, d, title, types);
            wb.write(out);
            String file = "horario-" + slug(d.schedule().branchName()) + "-" + period + ".xlsx";
            return new ExportFile(file, out.toByteArray());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void grid(XSSFWorkbook wb, Styles st, ScheduleDetail d, YearMonth period, String title,
                      Map<Long, ShiftTypeResponse> types) {
        XSSFSheet sh = wb.createSheet("Grilla");
        int days = period.lengthOfMonth();
        Row t = sh.createRow(0);
        cell(t, 0, title, st.title);
        sh.addMergedRegion(new CellRangeAddress(0, 0, 0, Math.min(days + 1, 12)));

        Row h1 = sh.createRow(2), h2 = sh.createRow(3);
        cell(h1, 0, "Empleado", st.header);
        cell(h2, 0, "", st.header);
        for (int i = 1; i <= days; i++) {
            LocalDate date = period.atDay(i);
            boolean weekend = date.getDayOfWeek().getValue() >= 6;
            cell(h1, i, date.getDayOfWeek().getDisplayName(TextStyle.SHORT, ES).substring(0, 2).toUpperCase(ES),
                    weekend ? st.headerWeekend : st.header);
            cell(h2, i, String.valueOf(i), weekend ? st.headerWeekend : st.header);
        }
        cell(h1, days + 1, "Horas", st.header);
        cell(h2, days + 1, "", st.header);

        Map<String, List<ShiftResponse>> byCell = new HashMap<>();
        d.shifts().forEach(s -> byCell.computeIfAbsent(s.membershipId() + "|" + s.workDate(), k -> new ArrayList<>()).add(s));

        int r = 4;
        for (PlanEmployee e : d.employees()) {
            Row row = sh.createRow(r++);
            String name = e.lastName() + ", " + e.firstName() + (e.floater() ? " (franquero)" : "");
            cell(row, 0, name, st.name);
            double total = 0;
            for (int i = 1; i <= days; i++) {
                List<ShiftResponse> list = byCell.getOrDefault(e.membershipId() + "|" + period.atDay(i), List.of());
                total += list.stream().filter(s -> !s.dayOff()).mapToDouble(ShiftResponse::hours).sum();
                cell(row, i, text(list), list.isEmpty() ? st.empty : st.forType(list.getFirst(), types));
            }
            Cell c = row.createCell(days + 1);
            c.setCellValue(Math.round(total * 10) / 10.0);
            c.setCellStyle(st.number);
        }

        // Vacantes: una fila por "carril" para que no se pisen varias vacantes del mismo día
        Map<LocalDate, List<ShiftResponse>> vacants = new TreeMap<>();
        d.shifts().stream().filter(s -> s.membershipId() == null)
                .forEach(s -> vacants.computeIfAbsent(s.workDate(), k -> new ArrayList<>()).add(s));
        int lanes = vacants.values().stream().mapToInt(List::size).max().orElse(0);
        for (int lane = 0; lane < lanes; lane++) {
            Row row = sh.createRow(r++);
            cell(row, 0, "Vacante", st.vacantName);
            for (int i = 1; i <= days; i++) {
                List<ShiftResponse> list = vacants.getOrDefault(period.atDay(i), List.of());
                cell(row, i, lane < list.size() ? text(List.of(list.get(lane))) : "", lane < list.size() ? st.vacant : st.empty);
            }
        }

        Row cov = sh.createRow(r + 1);
        cell(cov, 0, "Personas trabajando", st.header);
        for (int i = 1; i <= days; i++) {
            LocalDate date = period.atDay(i);
            long people = d.shifts().stream().filter(s -> s.workDate().equals(date) && !s.dayOff() && s.membershipId() != null)
                    .map(ShiftResponse::membershipId).distinct().count();
            Cell c = cov.createCell(i);
            c.setCellValue(people);
            c.setCellStyle(st.number);
        }

        sh.setColumnWidth(0, 30 * 256);
        for (int i = 1; i <= days; i++) sh.setColumnWidth(i, 12 * 256);
        sh.setColumnWidth(days + 1, 8 * 256);
        sh.createFreezePane(1, 4);
        sh.getPrintSetup().setLandscape(true);
        sh.setFitToPage(true);
        sh.getPrintSetup().setFitWidth((short) 1);
        sh.getPrintSetup().setFitHeight((short) 0);
    }

    private void detail(XSSFWorkbook wb, Styles st, ScheduleDetail d, String title, Map<Long, ShiftTypeResponse> types) {
        XSSFSheet sh = wb.createSheet("Turnos");
        cell(sh.createRow(0), 0, title, st.title);
        String[] cols = {"Fecha", "Día", "Empleado", "Tipo", "Entrada", "Salida", "Pausa (cortado)", "Horas", "Estado", "Observaciones"};
        Row h = sh.createRow(2);
        for (int i = 0; i < cols.length; i++) cell(h, i, cols[i], st.header);
        int r = 3;
        List<ShiftResponse> sorted = new ArrayList<>(d.shifts());
        sorted.sort(Comparator.comparing(ShiftResponse::workDate)
                .thenComparing(s -> s.startTime() == null ? LocalTime.MAX : s.startTime()));
        for (ShiftResponse s : sorted) {
            Row row = sh.createRow(r++);
            ShiftTypeResponse type = s.shiftTypeId() == null ? null : types.get(s.shiftTypeId());
            cell(row, 0, s.workDate().format(DATE), null);
            cell(row, 1, s.workDate().getDayOfWeek().getDisplayName(TextStyle.FULL, ES), null);
            cell(row, 2, s.employeeName() == null ? "Vacante" : s.employeeName(), null);
            cell(row, 3, s.dayOff() ? "Franco" : type == null ? "Personalizado" : type.name(), null);
            cell(row, 4, s.startTime() == null ? "" : s.startTime().format(HM), null);
            cell(row, 5, s.endTime() == null ? "" : s.endTime().format(HM) + (s.overnight() ? " (+1)" : ""), null);
            cell(row, 6, s.breakStart() == null ? "" : s.breakStart().format(HM) + "–" + s.breakEnd().format(HM), null);
            Cell hours = row.createCell(7);
            hours.setCellValue(s.hours());
            hours.setCellStyle(st.number);
            cell(row, 8, switch (s.status()) {
                case ACTIVE -> "Vigente";
                case MODIFIED -> "Modificado";
                case SWAPPED -> "Intercambiado";
                case CANCELLED -> "Cancelado";
            }, null);
            cell(row, 9, s.notes() == null ? "" : s.notes(), null);
        }
        int[] widths = {12, 12, 28, 16, 9, 12, 14, 8, 14, 40};
        for (int i = 0; i < widths.length; i++) sh.setColumnWidth(i, widths[i] * 256);
        sh.createFreezePane(0, 3);
        if (r > 3) sh.setAutoFilter(new CellRangeAddress(2, r - 1, 0, cols.length - 1));
    }

    private static String text(List<ShiftResponse> list) {
        StringJoiner j = new StringJoiner("\n");
        for (ShiftResponse s : list) {
            j.add(s.dayOff() ? "Franco" : s.breakStart() != null
                    ? s.startTime().format(HM) + "-" + s.breakStart().format(HM) + " / " + s.breakEnd().format(HM) + "-" + s.endTime().format(HM) + (s.overnight() ? "*" : "")
                    : s.startTime().format(HM) + "-" + s.endTime().format(HM) + (s.overnight() ? "*" : ""));
        }
        return j.toString();
    }

    private static void cell(Row row, int col, String value, CellStyle style) {
        Cell c = row.createCell(col);
        c.setCellValue(value);
        if (style != null) c.setCellStyle(style);
    }

    private static String slug(String s) {
        String n = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return n.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("(^-|-$)", "");
    }

    /** Estilos del libro; los colores de cada tipo de turno se crean una sola vez. */
    private static final class Styles {
        final XSSFWorkbook wb;
        final CellStyle title, header, headerWeekend, name, vacantName, empty, number, vacant;
        final Map<String, CellStyle> byColor = new HashMap<>();

        Styles(XSSFWorkbook wb) {
            this.wb = wb;
            Font bold = wb.createFont();
            bold.setBold(true);
            Font big = wb.createFont();
            big.setBold(true);
            big.setFontHeightInPoints((short) 14);

            title = wb.createCellStyle();
            title.setFont(big);
            header = bordered(fill("#e2e8f0"));
            header.setFont(bold);
            header.setAlignment(HorizontalAlignment.CENTER);
            headerWeekend = bordered(fill("#cbd5e1"));
            headerWeekend.setFont(bold);
            headerWeekend.setAlignment(HorizontalAlignment.CENTER);
            name = bordered(wb.createCellStyle());
            vacantName = bordered(fill("#fee2e2"));
            vacantName.setFont(bold);
            empty = bordered(wb.createCellStyle());
            number = bordered(wb.createCellStyle());
            number.setAlignment(HorizontalAlignment.CENTER);
            vacant = shiftStyle("#fecaca");
        }

        CellStyle forType(ShiftResponse s, Map<Long, ShiftTypeResponse> types) {
            ShiftTypeResponse t = s.shiftTypeId() == null ? null : types.get(s.shiftTypeId());
            String color = s.dayOff() ? "#e2e8f0" : t == null ? "#f1f5f9" : lighten(t.color());
            return byColor.computeIfAbsent(color, this::shiftStyle);
        }

        private CellStyle shiftStyle(String color) {
            XSSFCellStyle st = bordered(fill(color));
            st.setAlignment(HorizontalAlignment.CENTER);
            st.setVerticalAlignment(VerticalAlignment.CENTER);
            st.setWrapText(true);
            return st;
        }

        private XSSFCellStyle fill(String hex) {
            XSSFCellStyle st = wb.createCellStyle();
            st.setFillForegroundColor(new XSSFColor(rgb(hex), null));
            st.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            return st;
        }

        private static <T extends CellStyle> T bordered(T st) {
            st.setBorderTop(BorderStyle.THIN);
            st.setBorderBottom(BorderStyle.THIN);
            st.setBorderLeft(BorderStyle.THIN);
            st.setBorderRight(BorderStyle.THIN);
            return st;
        }

        private static byte[] rgb(String hex) {
            int v = Integer.parseInt(hex.substring(1), 16);
            return new byte[]{(byte) (v >> 16), (byte) (v >> 8), (byte) v};
        }

        /** Mezcla el color con blanco para que el texto se lea bien. */
        private static String lighten(String hex) {
            byte[] c = rgb(hex);
            StringBuilder sb = new StringBuilder("#");
            for (byte b : c) sb.append(String.format("%02x", (int) ((b & 0xff) * 0.35 + 255 * 0.65)));
            return sb.toString();
        }
    }
}
