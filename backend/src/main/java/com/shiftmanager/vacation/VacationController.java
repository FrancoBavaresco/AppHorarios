package com.shiftmanager.vacation;

import com.shiftmanager.common.security.CurrentUserProvider;
import com.shiftmanager.vacation.VacationDtos.*;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Vacaciones. Empleados: ver períodos y lugares, pedir y cancelar lo propio. Encargados: períodos, cupo y aprobación. */
@RestController
@RequestMapping("/api/vacations")
public class VacationController {
    private final VacationService service;
    private final CurrentUserProvider currentUser;

    public VacationController(VacationService service, CurrentUserProvider currentUser) {
        this.service = service;
        this.currentUser = currentUser;
    }

    @GetMapping("/board")
    public Board board() {
        return service.board(currentUser.get());
    }

    @GetMapping("/mine")
    public List<VacationResponse> mine() {
        return service.mine(currentUser.get());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public VacationResponse request(@Valid @RequestBody CreateRequest req) {
        return service.request(currentUser.get(), req);
    }

    @PostMapping("/{id}/cancel")
    public VacationResponse cancel(@PathVariable Long id) {
        return service.cancel(currentUser.get(), id);
    }

    @GetMapping
    @PreAuthorize("hasRole('MANAGER')")
    public List<VacationResponse> search(@RequestParam(required = false) VacationRequest.Status status,
                                         @RequestParam(required = false) Long branchId) {
        return service.search(currentUser.get(), status, branchId);
    }

    @PostMapping("/{id}/approve")
    @PreAuthorize("hasRole('MANAGER')")
    public VacationResponse approve(@PathVariable Long id, @Valid @RequestBody(required = false) ReviewRequest req) {
        return service.review(currentUser.get(), id, true, req == null ? null : req.comment(), req != null && req.freeShifts());
    }

    @PostMapping("/{id}/reject")
    @PreAuthorize("hasRole('MANAGER')")
    public VacationResponse reject(@PathVariable Long id, @Valid @RequestBody(required = false) ReviewRequest req) {
        return service.review(currentUser.get(), id, false, req == null ? null : req.comment(), false);
    }

    /** Vacaciones ya aprobadas que quedaron con turnos encima: los deja vacantes. */
    @PostMapping("/{id}/free-shifts")
    @PreAuthorize("hasRole('MANAGER')")
    public VacationResponse freeShifts(@PathVariable Long id) {
        return service.freeShifts(currentUser.get(), id);
    }

    @GetMapping("/periods")
    @PreAuthorize("hasRole('MANAGER')")
    public List<PeriodResponse> periods() {
        return service.periods(currentUser.get());
    }

    @PostMapping("/periods")
    @PreAuthorize("hasRole('MANAGER')")
    @ResponseStatus(HttpStatus.CREATED)
    public PeriodResponse createPeriod(@Valid @RequestBody PeriodRequest req) {
        return service.createPeriod(currentUser.get(), req);
    }

    @PutMapping("/periods/{id}")
    @PreAuthorize("hasRole('MANAGER')")
    public PeriodResponse updatePeriod(@PathVariable Long id, @Valid @RequestBody PeriodRequest req) {
        return service.updatePeriod(currentUser.get(), id, req);
    }

    @PostMapping("/periods/{id}/close")
    @PreAuthorize("hasRole('MANAGER')")
    public PeriodResponse closePeriod(@PathVariable Long id) {
        return service.setPeriodActive(currentUser.get(), id, false);
    }

    @PostMapping("/periods/{id}/open")
    @PreAuthorize("hasRole('MANAGER')")
    public PeriodResponse openPeriod(@PathVariable Long id) {
        return service.setPeriodActive(currentUser.get(), id, true);
    }

    @GetMapping("/capacity")
    @PreAuthorize("hasRole('MANAGER')")
    public List<CapacityResponse> capacity() {
        return service.capacity(currentUser.get());
    }

    @PutMapping("/capacity/{branchId}")
    @PreAuthorize("hasRole('MANAGER')")
    public CapacityResponse setCapacity(@PathVariable Long branchId, @Valid @RequestBody CapacityRequest req) {
        return service.setCapacity(currentUser.get(), branchId, req.maxOnVacation());
    }
}
