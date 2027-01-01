package com.shiftmanager.branch;

import com.shiftmanager.branch.BranchDtos.*;
import com.shiftmanager.common.security.CurrentUserProvider;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Horario de apertura y cierre: se lee con la sucursal (BranchResponse); acá se cambia y se guardan los predefinidos. */
@RestController
@RequestMapping("/api")
@PreAuthorize("hasRole('MANAGER')")
public class OpeningHoursController {
    private final OpeningHoursService service;
    private final CurrentUserProvider currentUser;

    public OpeningHoursController(OpeningHoursService service, CurrentUserProvider currentUser) {
        this.service = service;
        this.currentUser = currentUser;
    }

    @PutMapping("/branches/opening-hours")
    public List<BranchResponse> apply(@Valid @RequestBody OpeningHoursRequest req) {
        return service.apply(currentUser.get(), req);
    }

    @GetMapping("/opening-templates")
    public List<OpeningTemplateResponse> templates() {
        return service.templates(currentUser.get());
    }

    @PostMapping("/opening-templates")
    @ResponseStatus(HttpStatus.CREATED)
    public OpeningTemplateResponse create(@Valid @RequestBody OpeningTemplateRequest req) {
        return service.create(currentUser.get(), req);
    }

    @PutMapping("/opening-templates/{id}")
    public OpeningTemplateResponse update(@PathVariable Long id, @Valid @RequestBody OpeningTemplateRequest req) {
        return service.update(currentUser.get(), id, req);
    }

    @DeleteMapping("/opening-templates/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        service.delete(currentUser.get(), id);
    }
}
