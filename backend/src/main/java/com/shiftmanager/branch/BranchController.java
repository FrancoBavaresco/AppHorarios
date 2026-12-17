package com.shiftmanager.branch;

import com.shiftmanager.audit.AuditService.AuditEntry;
import com.shiftmanager.branch.BranchDtos.BranchRequest;
import com.shiftmanager.branch.BranchDtos.BranchResponse;
import com.shiftmanager.common.security.CurrentUserProvider;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Sucursales. Consultarlas: cualquier miembro. Administrarlas: encargados. Se desactivan, no se eliminan. */
@RestController
@RequestMapping("/api/branches")
public class BranchController {
    private final BranchService service;
    private final CurrentUserProvider currentUser;

    public BranchController(BranchService service, CurrentUserProvider currentUser) {
        this.service = service;
        this.currentUser = currentUser;
    }

    @GetMapping
    public List<BranchResponse> list() {
        return service.list(currentUser.get());
    }

    @GetMapping("/{id}")
    public BranchResponse get(@PathVariable Long id) {
        return service.get(currentUser.get(), id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('MANAGER')")
    public BranchResponse create(@Valid @RequestBody BranchRequest req) {
        return service.create(currentUser.get(), req);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('MANAGER')")
    public BranchResponse update(@PathVariable Long id, @Valid @RequestBody BranchRequest req) {
        return service.update(currentUser.get(), id, req);
    }

    @PostMapping("/{id}/deactivate")
    @PreAuthorize("hasRole('MANAGER')")
    public BranchResponse deactivate(@PathVariable Long id) {
        return service.setActive(currentUser.get(), id, false);
    }

    @PostMapping("/{id}/activate")
    @PreAuthorize("hasRole('MANAGER')")
    public BranchResponse activate(@PathVariable Long id) {
        return service.setActive(currentUser.get(), id, true);
    }

    @GetMapping("/{id}/history")
    @PreAuthorize("hasRole('MANAGER')")
    public List<AuditEntry> history(@PathVariable Long id) {
        return service.history(currentUser.get(), id);
    }
}
