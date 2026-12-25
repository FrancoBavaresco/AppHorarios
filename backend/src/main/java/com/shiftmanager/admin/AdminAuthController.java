package com.shiftmanager.admin;

import com.shiftmanager.admin.AdminAuthService.AdminLoginRequest;
import com.shiftmanager.admin.AdminAuthService.AdminLoginResponse;
import com.shiftmanager.common.security.LoginThrottle;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/auth")
public class AdminAuthController {
    private final AdminAuthService service;
    private final LoginThrottle throttle;

    public AdminAuthController(AdminAuthService service, LoginThrottle throttle) {
        this.service = service;
        this.throttle = throttle;
    }

    /**
     * Mismo freno de intentos que el login normal: contraseñas y códigos erróneos cuentan igual, y solo el ingreso
     * completo (no la contraseña sola) borra los fallos.
     */
    @PostMapping("/login")
    public AdminLoginResponse login(@Valid @RequestBody AdminLoginRequest req, HttpServletRequest http) {
        return throttle.attempt("admin:" + req.email(), http, () -> service.login(req),
                r -> r.status() == AdminAuthService.Status.OK);
    }
}
