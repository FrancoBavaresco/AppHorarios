package com.shiftmanager.auth;

import com.shiftmanager.auth.AuthDtos.*;
import com.shiftmanager.common.error.InvalidRequestException;
import com.shiftmanager.common.security.CurrentUser;
import com.shiftmanager.common.security.CurrentUserProvider;
import com.shiftmanager.common.security.LoginThrottle;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.web.bind.annotation.*;

/** «Mi cuenta»: siempre opera sobre la persona autenticada. */
@RestController
@RequestMapping("/api/account")
public class AccountController {
    private final AccountService account;
    private final CurrentUserProvider currentUser;
    private final LoginThrottle throttle;

    public AccountController(AccountService account, CurrentUserProvider currentUser, LoginThrottle throttle) {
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

    /** Devuelve una sesión nueva: las anteriores, incluida la de este dispositivo, dejan de valer. */
    @PostMapping("/password")
    public TokenResponse changePassword(@Valid @RequestBody ChangePasswordRequest req, HttpServletRequest http) {
        CurrentUser cu = currentUser.get();
        try {
            // Con una sesión ajena abierta se podría probar suerte con la contraseña actual: mismo freno que el login
            return throttle.attempt(cu.email(), http, () -> account.changePassword(cu, req, currentUser.remembered()));
        } catch (BadCredentialsException ex) {
            // 400 y no 401: la sesión sigue siendo válida
            throw new InvalidRequestException(ex.getMessage());
        }
    }
}
