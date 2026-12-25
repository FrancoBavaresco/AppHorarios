package com.shiftmanager.scheduling;

import com.shiftmanager.audit.AuditService.AuditEntry;
import com.shiftmanager.common.security.CurrentUserProvider;
import com.shiftmanager.scheduling.SchedulingDtos.*;
import jakarta.validation.Valid;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Calendarios mensuales y sus turnos: solo encargados. La planilla completa y sus exportaciones llevan notas, horas
 * pactadas y turnos de otras sucursales; el personal consulta la suya con {@link CalendarService} (/api/calendar).
 */
@RestController
@RequestMapping("/api/schedules")
public class ScheduleController {
    private final ScheduleService schedules;
    private final ShiftService shifts;
    private final ScheduleIssuesService issues;
    private final ScheduleStatsService stats;
    private final ScheduleExportService export;
    private final SchedulePdfService pdf;
    private final CurrentUserProvider currentUser;

    public ScheduleController(ScheduleService schedules, ShiftService shifts, ScheduleIssuesService issues,
                              ScheduleStatsService stats, ScheduleExportService export, SchedulePdfService pdf, CurrentUserProvider currentUser) {
        this.pdf = pdf;
        this.schedules = schedules;
        this.shifts = shifts;
        this.issues = issues;
        this.stats = stats;
        this.export = export;
        this.currentUser = currentUser;
    }

    @GetMapping
    public List<ScheduleSummary> list(@RequestParam(required = false) Long branchId) {
        return schedules.list(currentUser.get(), branchId);
    }

    /** Historial de una sucursal: traslados y cambios de todos sus calendarios (los más recientes, hasta `limit`). */
    @GetMapping("/branch-history")
    @PreAuthorize("hasRole('MANAGER')")
    public List<BranchHistoryEntry> branchHistory(@RequestParam Long branchId, @RequestParam(defaultValue = "100") int limit) {
        return schedules.branchHistory(currentUser.get(), branchId, Math.clamp(limit, 1, 5000));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasRole('MANAGER')")
    public ScheduleDetail detail(@PathVariable Long id) {
        return schedules.detail(currentUser.get(), id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('MANAGER')")
    public CreateScheduleResponse create(@Valid @RequestBody CreateScheduleRequest req) {
        return schedules.create(currentUser.get(), req);
    }

    @PostMapping("/{id}/shifts")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('MANAGER')")
    public ShiftResponse createShift(@PathVariable Long id, @Valid @RequestBody ShiftRequest req) {
        return shifts.create(currentUser.get(), id, req);
    }

    @PutMapping("/{id}/shifts/{shiftId}")
    @PreAuthorize("hasRole('MANAGER')")
    public ShiftResponse updateShift(@PathVariable Long id, @PathVariable Long shiftId, @Valid @RequestBody ShiftRequest req) {
        return shifts.update(currentUser.get(), id, shiftId, req);
    }

    @DeleteMapping("/{id}/shifts/{shiftId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('MANAGER')")
    public void deleteShift(@PathVariable Long id, @PathVariable Long shiftId) {
        shifts.delete(currentUser.get(), id, shiftId);
    }

    /** Varios altas, cambios o bajas de turnos de una vez (copiar y pegar en la grilla, plantillas en varias celdas). */
    @PostMapping("/{id}/shifts/batch")
    @PreAuthorize("hasRole('MANAGER')")
    public BatchResult batch(@PathVariable Long id, @Valid @RequestBody BatchRequest req) {
        return shifts.batch(currentUser.get(), id, req);
    }

    @PostMapping("/{id}/copy")
    @PreAuthorize("hasRole('MANAGER')")
    public CopyResult copy(@PathVariable Long id, @Valid @RequestBody CopyRequest req) {
        return shifts.copy(currentUser.get(), id, req);
    }

    @PostMapping("/{id}/publish")
    @PreAuthorize("hasRole('MANAGER')")
    public VersionSummary publish(@PathVariable Long id, @Valid @RequestBody(required = false) PublishRequest req) {
        return schedules.publish(currentUser.get(), id, req);
    }

    @GetMapping("/{id}/issues")
    @PreAuthorize("hasRole('MANAGER')")
    public List<Issue> issues(@PathVariable Long id) {
        return issues.issues(currentUser.get(), id);
    }

    @GetMapping("/{id}/stats")
    @PreAuthorize("hasRole('MANAGER')")
    public ScheduleStatsService.ScheduleStats stats(@PathVariable Long id) {
        return stats.stats(currentUser.get(), id);
    }

    /** Excel con la grilla del mes y el detalle de turnos; con format=pdf, la grilla imprimible en PDF. */
    @GetMapping("/{id}/export")
    @PreAuthorize("hasRole('MANAGER')")
    public ResponseEntity<byte[]> export(@PathVariable Long id, @RequestParam(defaultValue = "xlsx") String format) {
        if ("pdf".equalsIgnoreCase(format)) {
            var file = pdf.export(currentUser.get(), id);
            return ResponseEntity.ok()
                    .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                            .filename(file.fileName(), java.nio.charset.StandardCharsets.UTF_8).build().toString())
                    .contentType(MediaType.APPLICATION_PDF)
                    .body(file.content());
        }
        var file = export.export(currentUser.get(), id);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(file.fileName()).build().toString())
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(file.content());
    }

    @GetMapping("/{id}/versions")
    @PreAuthorize("hasRole('MANAGER')")
    public List<VersionSummary> versions(@PathVariable Long id) {
        return schedules.versions(currentUser.get(), id);
    }

    @GetMapping("/{id}/versions/{number}")
    @PreAuthorize("hasRole('MANAGER')")
    public VersionDetail version(@PathVariable Long id, @PathVariable int number) {
        return schedules.version(currentUser.get(), id, number);
    }

    @GetMapping("/{id}/changes")
    @PreAuthorize("hasRole('MANAGER')")
    public List<AuditEntry> changes(@PathVariable Long id) {
        return schedules.changes(currentUser.get(), id);
    }
}
