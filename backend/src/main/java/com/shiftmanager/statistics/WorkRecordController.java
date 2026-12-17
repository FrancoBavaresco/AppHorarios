package com.shiftmanager.statistics;

import com.shiftmanager.common.security.CurrentUserProvider;
import com.shiftmanager.statistics.WorkRecordDtos.*;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;

/** Horas trabajadas registradas: el encargado carga, importa y corrige; cada empleado consulta las suyas. */
@RestController
@RequestMapping("/api/work-records")
public class WorkRecordController {
    private final WorkRecordService service;
    private final WorkRecordImportService importer;
    private final CurrentUserProvider currentUser;

    public WorkRecordController(WorkRecordService service, WorkRecordImportService importer, CurrentUserProvider currentUser) {
        this.service = service;
        this.importer = importer;
        this.currentUser = currentUser;
    }

    @GetMapping
    @PreAuthorize("hasRole('MANAGER')")
    public WorkSheet sheet(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                           @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                           @RequestParam(required = false) Long branchId,
                           @RequestParam(required = false) Long membershipId) {
        return service.sheet(currentUser.get(), from, to, branchId, membershipId);
    }

    @GetMapping("/mine")
    public WorkSheet mine(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                          @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        var cu = currentUser.get();
        return service.sheet(cu, from, to, null, cu.membershipId());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('MANAGER')")
    public WorkRecordResponse create(@Valid @RequestBody WorkRecordRequest req) {
        return service.create(currentUser.get(), req);
    }

    @PostMapping("/confirm")
    @PreAuthorize("hasRole('MANAGER')")
    public ConfirmResult confirm(@Valid @RequestBody ConfirmRequest req) {
        return service.confirm(currentUser.get(), req);
    }

    /** Importa fichajes de un CSV (email, fecha, entrada, salida[, nota]); informa las filas omitidas. */
    @PostMapping("/import")
    @PreAuthorize("hasRole('MANAGER')")
    public ImportResult importCsv(@Valid @RequestBody ImportRequest req) {
        return importer.importCsv(currentUser.get(), req);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('MANAGER')")
    public WorkRecordResponse update(@PathVariable Long id, @Valid @RequestBody WorkRecordUpdate req) {
        return service.update(currentUser.get(), id, req);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('MANAGER')")
    public void delete(@PathVariable Long id) {
        service.delete(currentUser.get(), id);
    }
}
