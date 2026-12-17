package com.shiftmanager.scheduling;

import com.shiftmanager.common.security.CurrentUserProvider;
import com.shiftmanager.scheduling.SchedulingDtos.ShiftTypeRequest;
import com.shiftmanager.scheduling.SchedulingDtos.ShiftTypeResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Tipos de turno de la empresa. Se desactivan (active=false), no se eliminan. */
@RestController
@RequestMapping("/api/shift-types")
public class ShiftTypeController {
    private final ShiftTypeService service;
    private final CurrentUserProvider currentUser;

    public ShiftTypeController(ShiftTypeService service, CurrentUserProvider currentUser) {
        this.service = service;
        this.currentUser = currentUser;
    }

    @GetMapping
    public List<ShiftTypeResponse> list() {
        return service.list(currentUser.get().companyId()).stream().map(ShiftTypeResponse::from).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('MANAGER')")
    public ShiftTypeResponse create(@Valid @RequestBody ShiftTypeRequest req) {
        return service.create(currentUser.get(), req);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('MANAGER')")
    public ShiftTypeResponse update(@PathVariable Long id, @Valid @RequestBody ShiftTypeRequest req) {
        return service.update(currentUser.get(), id, req);
    }
}
