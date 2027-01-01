package com.shiftmanager.absence;

import com.shiftmanager.absence.AbsenceDtos.*;
import com.shiftmanager.common.security.CurrentUserProvider;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Faltas y licencias. El empleado avisa y ve lo propio; el encargado registra, confirma, corrige y anula. */
@RestController
@RequestMapping("/api/absences")
public class AbsenceController {
    private final AbsenceService service;
    private final CurrentUserProvider currentUser;

    public AbsenceController(AbsenceService service, CurrentUserProvider currentUser) {
        this.service = service;
        this.currentUser = currentUser;
    }

    @GetMapping("/mine")
    public List<AbsenceResponse> mine() {
        return service.mine(currentUser.get());
    }

    @PostMapping("/report")
    @ResponseStatus(HttpStatus.CREATED)
    public AbsenceResponse report(@Valid @RequestBody ReportRequest req) {
        return service.report(currentUser.get(), req);
    }

    @PostMapping("/{id}/cancel")
    public AbsenceResponse cancel(@PathVariable Long id) {
        return service.cancel(currentUser.get(), id);
    }

    @GetMapping
    @PreAuthorize("hasRole('MANAGER')")
    public List<AbsenceResponse> search(@RequestParam(required = false) Absence.Status status,
                                        @RequestParam(required = false) Long branchId) {
        return service.search(currentUser.get(), status, branchId);
    }

    @PostMapping
    @PreAuthorize("hasRole('MANAGER')")
    @ResponseStatus(HttpStatus.CREATED)
    public AbsenceResponse record(@Valid @RequestBody RecordRequest req) {
        return service.record(currentUser.get(), req);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('MANAGER')")
    public AbsenceResponse update(@PathVariable Long id, @Valid @RequestBody RecordRequest req) {
        return service.update(currentUser.get(), id, req);
    }

    @PostMapping("/{id}/confirm")
    @PreAuthorize("hasRole('MANAGER')")
    public AbsenceResponse confirm(@PathVariable Long id, @Valid @RequestBody ReviewRequest req) {
        return service.review(currentUser.get(), id, true, req.comment(), req.freeShifts(), req.overVacation());
    }

    @PostMapping("/{id}/reject")
    @PreAuthorize("hasRole('MANAGER')")
    public AbsenceResponse reject(@PathVariable Long id, @Valid @RequestBody ReviewRequest req) {
        return service.review(currentUser.get(), id, false, req.comment(), false, false);
    }

    /** Ausencia ya confirmada con turnos encima: los deja vacantes. */
    @PostMapping("/{id}/free-shifts")
    @PreAuthorize("hasRole('MANAGER')")
    public AbsenceResponse freeShifts(@PathVariable Long id) {
        return service.freeShifts(currentUser.get(), id);
    }
}
