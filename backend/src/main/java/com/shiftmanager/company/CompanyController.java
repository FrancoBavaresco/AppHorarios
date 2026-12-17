package com.shiftmanager.company;

import com.shiftmanager.common.security.CurrentUserProvider;
import com.shiftmanager.company.CompanyDtos.CompanyResponse;
import com.shiftmanager.company.CompanyDtos.UpdateCompanyRequest;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/** Siempre opera sobre la empresa activa del usuario autenticado: no recibe company_id. */
@RestController
@RequestMapping("/api/company")
public class CompanyController {
    private final CompanyService service;
    private final CurrentUserProvider currentUser;

    public CompanyController(CompanyService service, CurrentUserProvider currentUser) {
        this.service = service;
        this.currentUser = currentUser;
    }

    @GetMapping
    public CompanyResponse get() {
        return CompanyResponse.from(service.getCurrent(currentUser.get()));
    }

    @PutMapping
    @PreAuthorize("hasRole('MANAGER')")
    public CompanyResponse update(@Valid @RequestBody UpdateCompanyRequest req) {
        return CompanyResponse.from(service.update(currentUser.get(), req));
    }
}
