package com.shiftmanager.auth;

import com.shiftmanager.common.validation.ValidTimeZone;
import com.shiftmanager.employee.Role;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;

public final class AuthDtos {
    private AuthDtos() {}

    public record RegisterRequest(
            @NotBlank @Size(max = 150) String companyName,
            @NotBlank @ValidTimeZone String timeZone,
            @NotBlank @Size(max = 100) String firstName,
            @NotBlank @Size(max = 100) String lastName,
            @NotBlank @Email @Size(max = 254) String email,
            @NotBlank @Size(min = 8, max = 72, message = "La contraseña debe tener entre 8 y 72 caracteres")
            String password) {}

    /** companyId es opcional: elige con cuál de sus empresas iniciar sesión (se valida la membresía). */
    public record LoginRequest(@NotBlank @Email String email, @NotBlank String password, Long companyId) {}

    public record TokenResponse(String accessToken, Instant expiresAt, MeResponse me) {}

    public record CompanyOption(Long companyId, String name, Role role) {}

    public record MeResponse(Long userId, String email, String firstName, String lastName,
                             Long companyId, String companyName, Role role, List<CompanyOption> companies) {}
}
