package com.shiftmanager.admin;

import com.shiftmanager.common.security.PlatformAdminAuthentication;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Panel de soporte: lectura sin datos personales y acciones seguras (no muestran contraseñas ni enlaces). Lo protege /api/admin/** = ROLE_PLATFORM_ADMIN. */
@RestController
@RequestMapping("/api/admin")
public class AdminController {
    private final AdminService service;
    private final AdminSupportService support;

    public AdminController(AdminService service, AdminSupportService support) {
        this.service = service;
        this.support = support;
    }

    public record ResetRequest(@NotBlank(message = "Escribí el correo") @Email(message = "Correo inválido") String email) {}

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

    @PostMapping("/companies/{id}/unlock")
    public AdminSupportService.ActionResult unlock(@PathVariable Long id, PlatformAdminAuthentication auth) {
        return support.unlock(auth.getPrincipal().userId(), id);
    }

    @PostMapping("/companies/{id}/resend-invitations")
    public AdminSupportService.ActionResult resendInvitations(@PathVariable Long id, PlatformAdminAuthentication auth) {
        return support.resendInvitations(auth.getPrincipal().userId(), id);
    }

    @PostMapping("/companies/{id}/password-reset")
    public AdminSupportService.ActionResult passwordReset(@PathVariable Long id, @Valid @RequestBody ResetRequest req,
                                                          PlatformAdminAuthentication auth) {
        return support.passwordReset(auth.getPrincipal().userId(), id, req.email());
    }
}
