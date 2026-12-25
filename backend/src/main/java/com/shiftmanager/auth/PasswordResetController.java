package com.shiftmanager.auth;

import com.shiftmanager.common.validation.MaxBytes;
import com.shiftmanager.auth.AuthDtos.ForgotPasswordRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** Endpoints públicos: pedir el enlace por correo y usarlo (su token es la credencial). */
@RestController
@RequestMapping("/api/auth/password-reset")
public class PasswordResetController {
    private final PasswordResetService service;

    public PasswordResetController(PasswordResetService service) { this.service = service; }

    public record ResetRequest(
            @NotBlank @MaxBytes(72) @Size(min = 8, max = 72, message = "La contraseña debe tener entre 8 y 72 caracteres")
            String password) {}

    /** «Olvidé mi contraseña»: responde igual exista o no la cuenta. */
    @PostMapping
    public ResponseEntity<Void> forgot(@Valid @RequestBody ForgotPasswordRequest req) {
        service.request(req.email());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{token}")
    public PasswordResetService.ResetInfo info(@PathVariable String token) { return service.info(token); }

    @PostMapping("/{token}")
    public ResponseEntity<Void> reset(@PathVariable String token, @Valid @RequestBody ResetRequest req) {
        service.reset(token, req.password());
        return ResponseEntity.noContent().build();
    }
}
