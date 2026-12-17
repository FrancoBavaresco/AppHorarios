package com.shiftmanager.statistics;

import com.shiftmanager.common.security.CurrentUserProvider;
import com.shiftmanager.statistics.StatisticsService.*;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.time.YearMonth;

/** RF-08: estadísticas personales (cualquier miembro) y de la empresa (encargados). */
@RestController
@RequestMapping("/api/statistics")
public class StatisticsController {
    private final StatisticsService service;
    private final StatisticsExportService export;
    private final StatisticsPdfService pdf;
    private final CurrentUserProvider currentUser;

    public StatisticsController(StatisticsService service, StatisticsExportService export, StatisticsPdfService pdf, CurrentUserProvider currentUser) {
        this.pdf = pdf;
        this.service = service;
        this.export = export;
        this.currentUser = currentUser;
    }

    @GetMapping("/me")
    public IndividualStats me(@RequestParam int year, @RequestParam int month) {
        var cu = currentUser.get();
        return service.individual(cu, cu.membershipId(), YearMonth.of(year, month));
    }

    /** Informe de horas propio del mes en PDF. */
    @GetMapping("/me/export")
    public ResponseEntity<byte[]> exportMe(@RequestParam int year, @RequestParam int month) {
        var cu = currentUser.get();
        return pdfResponse(pdf.individual(cu, cu.membershipId(), YearMonth.of(year, month)));
    }

    /** Informe de horas de una persona en PDF. */
    @GetMapping("/employees/{membershipId}/export")
    @PreAuthorize("hasRole('MANAGER')")
    public ResponseEntity<byte[]> exportEmployee(@PathVariable Long membershipId, @RequestParam int year, @RequestParam int month) {
        return pdfResponse(pdf.individual(currentUser.get(), membershipId, YearMonth.of(year, month)));
    }

    private static ResponseEntity<byte[]> pdfResponse(com.shiftmanager.common.pdf.PdfKit.PdfFile file) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(file.fileName(), StandardCharsets.UTF_8).build().toString())
                .contentType(MediaType.APPLICATION_PDF)
                .body(file.content());
    }

    @GetMapping("/employees/{membershipId}")
    @PreAuthorize("hasRole('MANAGER')")
    public IndividualStats employee(@PathVariable Long membershipId, @RequestParam int year, @RequestParam int month) {
        return service.individual(currentUser.get(), membershipId, YearMonth.of(year, month));
    }

    @GetMapping("/company")
    @PreAuthorize("hasRole('MANAGER')")
    public CompanyStats company(@RequestParam int year, @RequestParam int month, @RequestParam(required = false) Long branchId) {
        return service.company(currentUser.get(), YearMonth.of(year, month), branchId);
    }

    /** Informe mensual: Excel por defecto, PDF con format=pdf. */
    @GetMapping("/company/export")
    @PreAuthorize("hasRole('MANAGER')")
    public ResponseEntity<byte[]> exportCompany(@RequestParam int year, @RequestParam int month,
                                                @RequestParam(required = false) Long branchId,
                                                @RequestParam(defaultValue = "xlsx") String format) {
        if ("pdf".equalsIgnoreCase(format)) return pdfResponse(pdf.company(currentUser.get(), YearMonth.of(year, month), branchId));
        var file = export.export(currentUser.get(), YearMonth.of(year, month), branchId);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(file.fileName(), StandardCharsets.UTF_8).build().toString())
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(file.content());
    }
}
