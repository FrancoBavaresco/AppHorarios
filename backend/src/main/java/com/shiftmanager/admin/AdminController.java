package com.shiftmanager.admin;

import com.shiftmanager.common.security.PlatformAdminAuthentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Panel de soporte (nivel 1): solo lectura y sin datos personales. Lo protege /api/admin/** = ROLE_PLATFORM_ADMIN. */
@RestController
@RequestMapping("/api/admin")
public class AdminController {
    private final AdminService service;

    public AdminController(AdminService service) { this.service = service; }

    @GetMapping("/me")
    public PlatformAdminAuthentication.PlatformAdminPrincipal me(PlatformAdminAuthentication auth) {
        return auth.getPrincipal();
    }

    @GetMapping("/overview")
    public AdminService.Overview overview() { return service.overview(); }

    @GetMapping("/companies")
    public List<AdminService.CompanyRow> companies() { return service.companies(); }

    @GetMapping("/companies/{id}")
    public AdminService.CompanyDetail company(@PathVariable Long id, PlatformAdminAuthentication auth) {
        return service.company(auth.getPrincipal().userId(), id);
    }
}
