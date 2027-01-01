package com.shiftmanager.auth;

import com.shiftmanager.auth.AuthDtos.*;
import com.shiftmanager.common.error.InvalidRequestException;
import com.shiftmanager.common.security.CurrentUser;
import com.shiftmanager.common.security.CurrentUserProvider;
import com.shiftmanager.common.security.LoginThrottle;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.web.bind.annotation.*;

import java.util.function.Function;

/** «Mi cuenta»: siempre opera sobre la persona autenticada. */
@RestController
@RequestMapping("/api/account")
public class AccountController {
    private final AccountService account;
    private final CurrentUserProvider currentUser;
    private final LoginThrottle throttle;
    private final EmailVerificationService verification;

    public AccountController(AccountService account, CurrentUserProvider currentUser, LoginThrottle throttle,
                             EmailVerificationService verification) {
        this.verification = verification;
        this.account = account;
        this.currentUser = currentUser;
        this.throttle = throttle;
    }

    @GetMapping
    public AccountResponse get() {
        return account.get(currentUser.get());
    }

    @PutMapping
    public AccountResponse update(@Valid @RequestBody AccountRequest req) {
        return account.update(currentUser.get(), req);
    }

    /** Otro enlace para confirmar el correo propio. */
    @PostMapping("/verify-email")
    public VerificationSent verifyEmail() {
        return new VerificationSent(verification.resend(currentUser.get()));
    }

    /** Corrige el correo propio, solo mientras no esté confirmado. */
    @PostMapping("/email")
    public TokenResponse changeEmail(@Valid @RequestBody ChangeEmailRequest req, HttpServletRequest http) {
        return withPassword(http, cu -> account.changeEmail(cu, req, currentUser.remembered()));
    }

    /** Devuelve una sesión nueva: las anteriores, incluida la de este dispositivo, dejan de valer. */
    @PostMapping("/password")
    public TokenResponse changePassword(@Valid @RequestBody ChangePasswordRequest req, HttpServletRequest http) {
        return withPassword(http, cu -> account.changePassword(cu, req, currentUser.remembered()));
    }

    /** El dueño le pasa su rol a un encargado. Devuelve la sesión con el rol nuevo. */
    @PostMapping("/transfer-ownership")
    @PreAuthorize("hasRole('OWNER')")
    public TokenResponse transferOwnership(@Valid @RequestBody TransferOwnershipRequest req, HttpServletRequest http) {
        return withPassword(http, cu -> account.transferOwnership(cu, req, currentUser.remembered()));
    }

    /** Le pide al encargado o al dueño que borre los datos propios en esta empresa. */
    @PostMapping("/erasure-request")
    public AccountResponse requestErasure(@Valid @RequestBody ErasureRequest req, HttpServletRequest http) {
        return withPassword(http, cu -> account.requestErasure(cu, req));
    }

    @DeleteMapping("/erasure-request")
    public AccountResponse cancelErasure() {
        return account.cancelErasure(currentUser.get());
    }

    /** Con una sesión ajena abierta se podría probar suerte con la contraseña actual: mismo freno que el login. */
    private <T> T withPassword(HttpServletRequest http, Function<CurrentUser, T> action) {
        CurrentUser cu = currentUser.get();
        try {
            return throttle.attempt(cu.email(), http, () -> action.apply(cu));
        } catch (BadCredentialsException ex) {
            // 400 y no 401: la sesión sigue siendo válida
            throw new InvalidRequestException(ex.getMessage());
        }
    }
}
