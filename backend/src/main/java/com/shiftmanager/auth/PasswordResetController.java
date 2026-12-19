package com.shiftmanager.auth;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** Endpoints públicos: el token del enlace es la credencial. */
@RestController
@RequestMapping("/api/auth/password-reset")
public class PasswordResetController {
    private final PasswordResetService service;

    public PasswordResetController(PasswordResetService service) { this.service = service; }

    public record ResetRequest(
            @NotBlank @Size(min = 8, max = 72, message = "La contraseña debe tener entre 8 y 72 caracteres")
            String password) {}

    @GetMapping("/{token}")
    public PasswordResetService.ResetInfo info(@PathVariable String token) { return service.info(token); }

    @PostMapping("/{token}")
    public ResponseEntity<Void> reset(@PathVariable String token, @Valid @RequestBody ResetRequest req) {
        service.reset(token, req.password());
        return ResponseEntity.noContent().build();
    }
}
