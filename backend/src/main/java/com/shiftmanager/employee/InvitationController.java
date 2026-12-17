package com.shiftmanager.employee;

import com.shiftmanager.auth.AuthDtos.TokenResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.*;

/** Endpoints públicos: el token de la invitación es la credencial. */
@RestController
@RequestMapping("/api/invitations")
public class InvitationController {
    private final InvitationService service;

    public InvitationController(InvitationService service) {
        this.service = service;
    }

    public record AcceptRequest(
            @NotBlank @Size(min = 8, max = 72, message = "La contraseña debe tener entre 8 y 72 caracteres")
            String password) {}

    @GetMapping("/{token}")
    public InvitationService.InvitationInfo info(@PathVariable String token) {
        return service.info(token);
    }

    @PostMapping("/{token}/accept")
    public TokenResponse accept(@PathVariable String token, @Valid @RequestBody AcceptRequest req) {
        return service.accept(token, req.password());
    }
}
