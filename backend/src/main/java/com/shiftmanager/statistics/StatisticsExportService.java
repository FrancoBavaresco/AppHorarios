package com.shiftmanager.statistics;

import com.shiftmanager.common.security.CurrentUser;
import com.shiftmanager.statistics.StatisticsService.*;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.text.Normalizer;
import java.time.YearMonth;
import java.util.List;
import java.util.Locale;

/** Informe mensual en Excel: hoja "Empleados" (comparación) y hoja "Distribución" (tipos de turno y sucursales). */
@Service
public class StatisticsExportService {
    private final StatisticsService stats;

    public StatisticsExportService(StatisticsService stats) {
        this.stats = stats;
    }

    public record ExportFile(String fileName, byte[] content) {}

    public ExportFile export(CurrentUser cu, YearMonth period, Long branchId) {
        CompanyStats s = stats.company(cu, period, branchId);
        String scope = s.branchName() == null ? "Todas las sucursales" : s.branchName();
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            CellStyle title = wb.createCellStyle(), header = wb.createCellStyle(), total = wb.createCellStyle();
            Font big = wb.createFont(); big.setBold(true); big.setFontHeightInPoints((short) 14);
            Font bold = wb.createFont(); bold.setBold(true);
            title.setFont(big);
            header.setFont(bold);
            header.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
            header.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            total.setFont(bold);

            XSSFSheet emp = wb.createSheet("Empleados");
            text(emp, 0, 0, "Informe mensual — " + s.periodLabel() + " — " + scope, title);
            text(emp, 1, 0, "Horas programadas: calendarios publicados. Horas trabajadas: fichajes, importaciones y carga del encargado.", null);
            List<String> cols = List.of("Empleado", "Sucursal", "Hs esperadas", "Hs programadas", "Hs programadas a la fecha",
                    "Hs trabajadas registradas", "Diferencia", "Hs extras aprobadas", "Turnos", "Días programados",
                    "Días trabajados", "Francos", "Turnos sin registrar", "Turnos ausente");
            Row h = emp.createRow(3);
            for (int i = 0; i < cols.size(); i++) cell(h, i, header).setCellValue(cols.get(i));
            int r = 4;
            for (EmployeeRow e : s.employees()) {
                Row row = emp.createRow(r++);
                row.createCell(0).setCellValue(e.name() + (e.active() ? "" : " (baja)"));
                row.createCell(1).setCellValue(e.branchName() == null ? "" : e.branchName());
                if (e.expectedHours() != null) row.createCell(2).setCellValue(e.expectedHours());
                summary(row, 3, e.summary(), null);
            }
            Row t = emp.createRow(r);
            cell(t, 0, total).setCellValue("Total");
            summary(t, 3, s.totals(), total);
            for (int i = 0; i < cols.size(); i++) emp.autoSizeColumn(i);

            XSSFSheet dist = wb.createSheet("Distribución");
            text(dist, 0, 0, "Distribución de turnos — " + s.periodLabel() + " — " + scope, title);
            Row th = dist.createRow(2);
            String[] tc = {"Tipo de turno", "Turnos", "Horas"};
            for (int i = 0; i < tc.length; i++) cell(th, i, header).setCellValue(tc[i]);
            r = 3;
            for (TypeRow tr : s.types()) {
                Row row = dist.createRow(r++);
                row.createCell(0).setCellValue(tr.name());
                row.createCell(1).setCellValue(tr.shifts());
                row.createCell(2).setCellValue(tr.hours());
            }
            Row fr = dist.createRow(r++);
            fr.createCell(0).setCellValue("Francos");
            fr.createCell(1).setCellValue(s.totals().daysOff());
            if (!s.branches().isEmpty()) {
                r++;
                Row bh = dist.createRow(r++);
                String[] bc = {"Sucursal", "Hs programadas", "Hs trabajadas", "Hs extras", "Turnos", "Francos"};
                for (int i = 0; i < bc.length; i++) cell(bh, i, header).setCellValue(bc[i]);
                for (BranchRow b : s.branches()) {
                    Row row = dist.createRow(r++);
                    row.createCell(0).setCellValue(b.name());
                    row.createCell(1).setCellValue(b.scheduledHours());
                    row.createCell(2).setCellValue(b.workedHours());
                    row.createCell(3).setCellValue(b.overtimeHours());
                    row.createCell(4).setCellValue(b.shifts());
                    row.createCell(5).setCellValue(b.daysOff());
                }
            }
            for (int i = 0; i < 6; i++) dist.autoSizeColumn(i);

            wb.write(out);
            String slug = s.branchName() == null ? "empresa" : slug(s.branchName());
            return new ExportFile("informe-" + slug + "-" + period + ".xlsx", out.toByteArray());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void summary(Row row, int c, Summary s, CellStyle style) {
        double[] v = {s.scheduledHours(), s.scheduledHoursToDate(), s.workedHours(), s.differenceHours(), s.overtimeHours(),
                s.shifts(), s.scheduledDays(), s.workedDays(), s.daysOff(), s.unrecordedShifts(), s.absentShifts()};
        for (int i = 0; i < v.length; i++) cell(row, c + i, style).setCellValue(v[i]);
    }

    private static Cell cell(Row row, int c, CellStyle style) {
        Cell cell = row.createCell(c);
        if (style != null) cell.setCellStyle(style);
        return cell;
    }

    private static void text(XSSFSheet sh, int r, int c, String value, CellStyle style) {
        Row row = sh.getRow(r) == null ? sh.createRow(r) : sh.getRow(r);
        cell(row, c, style).setCellValue(value);
    }

    private static String slug(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-").replaceAll("(^-|-$)", "");
    }
}
