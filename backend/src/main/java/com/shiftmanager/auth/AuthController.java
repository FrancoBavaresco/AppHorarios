package com.shiftmanager.auth;

import com.shiftmanager.auth.AuthDtos.*;
import com.shiftmanager.common.security.CurrentUserProvider;
import com.shiftmanager.common.security.LoginThrottle;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class AuthController {
    private final AuthService auth;
    private final CurrentUserProvider currentUser;
    private final LoginThrottle throttle;
    private final PasswordResetService resets;
    private final EmailVerificationService verification;

    private final String privacyContact;

    public AuthController(AuthService auth, CurrentUserProvider currentUser, LoginThrottle throttle, PasswordResetService resets,
                          EmailVerificationService verification,
                          @org.springframework.beans.factory.annotation.Value("${app.privacy-contact:}") String privacyContact) {
        this.privacyContact = privacyContact.isBlank() ? null : privacyContact.trim();
        this.verification = verification;
        this.resets = resets;
        this.auth = auth;
        this.currentUser = currentUser;
        this.throttle = throttle;
    }

    @PostMapping("/auth/register")
    @ResponseStatus(HttpStatus.CREATED)
    public TokenResponse register(@Valid @RequestBody RegisterRequest req) {
        return auth.register(req);
    }

    @PostMapping("/auth/login")
    public TokenResponse login(@Valid @RequestBody LoginRequest req, HttpServletRequest http) {
        return throttle.attempt(req.email(), http, () -> auth.login(req));
    }

    @GetMapping("/auth/config")
    public AuthConfig config() {
        return new AuthConfig(auth.googleClientId(), resets.available(), privacyContact);
    }

    @PostMapping("/auth/google")
    public TokenResponse google(@Valid @RequestBody GoogleLoginRequest req, HttpServletRequest http) {
        if (req.password() == null) return auth.googleLogin(req);
        // Con contraseña (vincular Google) se puede probar suerte: mismo freno que el login
        return throttle.attempt(auth.googleEmail(req.credential()), http, () -> auth.googleLogin(req));
    }

    @PostMapping("/auth/register/google")
    @ResponseStatus(HttpStatus.CREATED)
    public TokenResponse registerWithGoogle(@Valid @RequestBody GoogleRegisterRequest req) {
        return auth.googleRegister(req);
    }

    @PostMapping("/auth/switch-company/{companyId}")
    public TokenResponse switchCompany(@PathVariable Long companyId) {
        return auth.switchCompany(currentUser.get(), companyId, currentUser.remembered());
    }

    /** Renueva una sesión que se mantiene: mientras se use la app, no vence. */
    @PostMapping("/auth/refresh")
    public TokenResponse refresh() {
        return auth.refresh(currentUser.get(), currentUser.remembered());
    }

    /** Confirmar el correo con el enlace que llegó (su token es la credencial; no abre sesión). */
    @PostMapping("/auth/verify-email/{token}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void verifyEmail(@PathVariable String token) {
        verification.confirm(token);
    }

    @GetMapping("/me")
    public MeResponse me() {
        return auth.me(currentUser.get());
    }
}
