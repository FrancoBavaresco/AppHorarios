package com.shiftmanager.employee;

import com.shiftmanager.auth.AuthService;
import com.shiftmanager.common.security.CurrentUserProvider;
import com.shiftmanager.common.security.LoginThrottle;
import jakarta.servlet.http.HttpServletRequest;
import com.shiftmanager.employee.EmployeeDtos.EmployeeResponse;
import com.shiftmanager.employee.JoinService.*;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Link de unión: /join/* es público (el código es la credencial); el resto es del encargado. */
@RestController
@RequestMapping("/api")
public class JoinController {
    private final JoinService service;
    private final CurrentUserProvider currentUser;
    private final LoginThrottle throttle;
    private final AuthService auth;

    public JoinController(JoinService service, CurrentUserProvider currentUser, LoginThrottle throttle, AuthService auth) {
        this.auth = auth;
        this.service = service;
        this.currentUser = currentUser;
        this.throttle = throttle;
    }

    @GetMapping("/join/{code}")
    public JoinInfo info(@PathVariable String code) {
        return service.info(code);
    }

    @PostMapping("/join/{code}")
    public JoinResult join(@PathVariable String code, @Valid @RequestBody PasswordJoin req, HttpServletRequest http) {
        // Con un correo que ya tiene cuenta se prueba su contraseña: mismo freno que el login.
        return throttle.attempt(req.email(), http, () -> service.joinWithPassword(code, req));
    }

    @PostMapping("/join/{code}/google")
    public JoinResult joinWithGoogle(@PathVariable String code, @Valid @RequestBody GoogleJoin req, HttpServletRequest http) {
        if (req.password() == null) return service.joinWithGoogle(code, req);
        return throttle.attempt(auth.googleEmail(req.credential()), http, () -> service.joinWithGoogle(code, req));
    }

    @GetMapping("/join-link")
    @PreAuthorize("hasRole('MANAGER')")
    public JoinLink link() {
        return service.link(currentUser.get());
    }

    @PutMapping("/join-link")
    @PreAuthorize("hasRole('MANAGER')")
    public JoinLink update(@RequestBody JoinLinkUpdate req) {
        return service.setEnabled(currentUser.get(), req.enabled());
    }

    @PostMapping("/join-link/regenerate")
    @PreAuthorize("hasRole('MANAGER')")
    public JoinLink regenerate() {
        return service.regenerate(currentUser.get());
    }

    @GetMapping("/join-requests")
    @PreAuthorize("hasRole('MANAGER')")
    public List<JoinRequestResponse> pending() {
        return service.pending(currentUser.get());
    }

    @PostMapping("/join-requests/reject-all")
    @PreAuthorize("hasRole('MANAGER')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void rejectAll() {
        service.rejectAll(currentUser.get());
    }

    @PostMapping("/join-requests/{id}/approve")
    @PreAuthorize("hasRole('MANAGER')")
    public EmployeeResponse approve(@PathVariable Long id, @Valid @RequestBody(required = false) ApproveRequest req) {
        return service.approve(currentUser.get(), id, req);
    }

    @PostMapping("/join-requests/{id}/reject")
    @PreAuthorize("hasRole('MANAGER')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reject(@PathVariable Long id) {
        service.reject(currentUser.get(), id);
    }
}
