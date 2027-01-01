package com.shiftmanager.employee;

import com.shiftmanager.common.security.CurrentUserProvider;
import com.shiftmanager.employee.EmployeeDtos.*;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** RF-02. Sin endpoint DELETE a propósito: los empleados se dan de baja, no se eliminan. */
@RestController
@RequestMapping("/api/employees")
@PreAuthorize("hasRole('MANAGER')")
public class EmployeeController {
    private final EmployeeService service;
    private final CurrentUserProvider currentUser;
    private final PersonalDataService personalData;

    public EmployeeController(EmployeeService service, CurrentUserProvider currentUser, PersonalDataService personalData) {
        this.personalData = personalData;
        this.service = service;
        this.currentUser = currentUser;
    }

    @GetMapping
    public List<EmployeeResponse> list(@RequestParam(defaultValue = "false") boolean includeInactive) {
        return service.list(currentUser.get(), includeInactive);
    }

    @GetMapping("/{id}")
    public EmployeeResponse get(@PathVariable Long id) {
        return service.get(currentUser.get(), id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CreateEmployeeResponse create(@Valid @RequestBody CreateEmployeeRequest req) {
        return service.create(currentUser.get(), req);
    }

    @PutMapping("/{id}")
    public EmployeeResponse update(@PathVariable Long id, @Valid @RequestBody UpdateEmployeeRequest req) {
        return service.update(currentUser.get(), id, req);
    }

    @PostMapping("/{id}/deactivate")
    public EmployeeResponse deactivate(@PathVariable Long id) {
        return service.deactivate(currentUser.get(), id);
    }

    @PostMapping("/{id}/activate")
    public EmployeeResponse activate(@PathVariable Long id) {
        return service.activate(currentUser.get(), id);
    }

    /** Borra los datos personales de alguien dado de baja. No se puede deshacer. */
    @PostMapping("/{id}/erase")
    public EmployeeResponse erase(@PathVariable Long id) {
        return personalData.erase(currentUser.get(), id);
    }

    @PostMapping("/{id}/invitation")
    public InvitationLink resendInvitation(@PathVariable Long id) {
        return service.resendInvitation(currentUser.get(), id);
    }

    /** Corrige el correo de un invitado: anula el enlace anterior y devuelve uno nuevo. */
    @PutMapping("/{id}/email")
    public InvitationLink changeInvitedEmail(@PathVariable Long id, @Valid @RequestBody InviteEmailRequest req) {
        return service.changeInvitedEmail(currentUser.get(), id, req.email());
    }

    @PostMapping("/{id}/transfer")
    public EmployeeResponse transfer(@PathVariable Long id, @Valid @RequestBody com.shiftmanager.branch.BranchDtos.TransferRequest req) {
        return service.transfer(currentUser.get(), id, req);
    }

    /** Cancela el traslado que todavía no empezó (o el cargado hoy por error). */
    @DeleteMapping("/{id}/transfer")
    public EmployeeResponse cancelTransfer(@PathVariable Long id) {
        return service.cancelTransfer(currentUser.get(), id);
    }

    @GetMapping("/{id}/branches")
    public List<com.shiftmanager.branch.BranchDtos.AssignmentResponse> branches(@PathVariable Long id) {
        return service.branchHistory(currentUser.get(), id);
    }

    @GetMapping("/{id}/history")
    public List<HistoryEntry> history(@PathVariable Long id) {
        return service.history(currentUser.get(), id);
    }
}
