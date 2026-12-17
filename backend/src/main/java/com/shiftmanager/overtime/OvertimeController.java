package com.shiftmanager.overtime;

import com.shiftmanager.common.security.CurrentUserProvider;
import com.shiftmanager.overtime.OvertimeDtos.*;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

/** RF-07: horas extras. Empleados: pedir y cancelar las propias. Encargados: aprobar, rechazar, cargar y anular. */
@RestController
@RequestMapping("/api/overtime")
public class OvertimeController {
    private final OvertimeService service;
    private final CurrentUserProvider currentUser;

    public OvertimeController(OvertimeService service, CurrentUserProvider currentUser) {
        this.service = service;
        this.currentUser = currentUser;
    }

    @GetMapping("/mine")
    public List<OvertimeResponse> mine() {
        return service.mine(currentUser.get());
    }

    @GetMapping
    @PreAuthorize("hasRole('MANAGER')")
    public List<OvertimeResponse> search(@RequestParam(required = false) OvertimeEntry.Status status,
                                         @RequestParam(required = false) Long membershipId,
                                         @RequestParam(required = false) Long branchId,
                                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return service.search(currentUser.get(), status, membershipId, branchId, from, to);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public OvertimeResponse request(@Valid @RequestBody OvertimeRequest req) {
        return service.request(currentUser.get(), req);
    }

    @PostMapping("/entries")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('MANAGER')")
    public OvertimeResponse record(@Valid @RequestBody OvertimeRequest req) {
        return service.record(currentUser.get(), req);
    }

    @PostMapping("/{id}/approve")
    @PreAuthorize("hasRole('MANAGER')")
    public OvertimeResponse approve(@PathVariable Long id, @Valid @RequestBody(required = false) ReviewRequest req) {
        return service.review(currentUser.get(), id, true, req == null ? null : req.comment());
    }

    @PostMapping("/{id}/reject")
    @PreAuthorize("hasRole('MANAGER')")
    public OvertimeResponse reject(@PathVariable Long id, @Valid @RequestBody(required = false) ReviewRequest req) {
        return service.review(currentUser.get(), id, false, req == null ? null : req.comment());
    }

    @PostMapping("/{id}/cancel")
    public OvertimeResponse cancel(@PathVariable Long id) {
        return service.cancel(currentUser.get(), id);
    }
}
