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
    private final CurrentUserProvider currentUser;

    public StatisticsController(StatisticsService service, StatisticsExportService export, CurrentUserProvider currentUser) {
        this.service = service;
        this.export = export;
        this.currentUser = currentUser;
    }

    @GetMapping("/me")
    public IndividualStats me(@RequestParam int year, @RequestParam int month) {
        var cu = currentUser.get();
        return service.individual(cu, cu.membershipId(), YearMonth.of(year, month));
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

    @GetMapping("/company/export")
    @PreAuthorize("hasRole('MANAGER')")
    public ResponseEntity<byte[]> exportCompany(@RequestParam int year, @RequestParam int month,
                                                @RequestParam(required = false) Long branchId) {
        var file = export.export(currentUser.get(), YearMonth.of(year, month), branchId);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(file.fileName(), StandardCharsets.UTF_8).build().toString())
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(file.content());
    }
}
