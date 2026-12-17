package com.shiftmanager.shiftswap;

import com.shiftmanager.common.security.CurrentUserProvider;
import com.shiftmanager.shiftswap.SwapDtos.*;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** RF-06: solicitudes de intercambio. Empleados: pedir, aceptar/rechazar, cancelar. Encargados: aprobar o rechazar. */
@RestController
@RequestMapping("/api/swaps")
public class ShiftSwapController {
    private final ShiftSwapService service;
    private final CurrentUserProvider currentUser;

    public ShiftSwapController(ShiftSwapService service, CurrentUserProvider currentUser) {
        this.service = service;
        this.currentUser = currentUser;
    }

    /** Solicitudes en las que participa la persona (enviadas y recibidas). */
    @GetMapping("/mine")
    public List<SwapResponse> mine() {
        return service.mine(currentUser.get());
    }

    @GetMapping
    @PreAuthorize("hasRole('MANAGER')")
    public List<SwapResponse> all(@RequestParam(defaultValue = "false") boolean pending) {
        return service.all(currentUser.get(), pending);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public SwapResponse request(@Valid @RequestBody SwapRequest req) {
        return service.request(currentUser.get(), req);
    }

    @PostMapping("/{id}/accept")
    public SwapResponse accept(@PathVariable Long id) {
        return service.respond(currentUser.get(), id, true);
    }

    @PostMapping("/{id}/reject")
    public SwapResponse reject(@PathVariable Long id) {
        return service.respond(currentUser.get(), id, false);
    }

    @PostMapping("/{id}/cancel")
    public SwapResponse cancel(@PathVariable Long id) {
        return service.cancel(currentUser.get(), id);
    }

    @PostMapping("/{id}/approve")
    @PreAuthorize("hasRole('MANAGER')")
    public SwapResponse approve(@PathVariable Long id, @Valid @RequestBody(required = false) ManagerDecision decision) {
        return service.decide(currentUser.get(), id, true, decision);
    }

    @PostMapping("/{id}/decline")
    @PreAuthorize("hasRole('MANAGER')")
    public SwapResponse decline(@PathVariable Long id, @Valid @RequestBody(required = false) ManagerDecision decision) {
        return service.decide(currentUser.get(), id, false, decision);
    }
}
