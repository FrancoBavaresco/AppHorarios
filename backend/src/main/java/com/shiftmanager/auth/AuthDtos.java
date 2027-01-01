package com.shiftmanager.auth;

import com.shiftmanager.common.validation.MaxBytes;
import com.shiftmanager.common.validation.ValidTimeZone;
import com.shiftmanager.employee.Role;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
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
            @NotBlank @MaxBytes(72) @Size(min = 8, max = 72, message = "La contraseña debe tener entre 8 y 72 caracteres")
            String password) {}

    /** companyId es opcional: elige con cuál de sus empresas iniciar sesión (se valida la membresía). */
    public record LoginRequest(@NotBlank @Email String email, @NotBlank String password, Long companyId, boolean remember) {}

    public record TokenResponse(String accessToken, Instant expiresAt, MeResponse me) {}

    /** credential: ID token que entrega el botón de Google. password: solo la primera vez (crearla o vincular Google). */
    public record GoogleLoginRequest(@NotBlank @Size(max = 4096) String credential, Long companyId,
                                     @MaxBytes(72) @Size(max = 72) String password, boolean remember) {}

    /** Alta de empresa con la cuenta de Google del encargado (nombre y correo salen de Google). */
    public record GoogleRegisterRequest(
            @NotBlank @Size(max = 4096) String credential,
            @NotBlank @Size(max = 150) String companyName,
            @NotBlank @ValidTimeZone String timeZone,
            @MaxBytes(72) @Size(max = 72) String password) {}

    /** Configuración pública del inicio de sesión: googleClientId null = Google desactivado; passwordReset = hay correo para mandar el enlace; privacyContact = correo para consultas de privacidad (puede faltar). */
    public record AuthConfig(String googleClientId, boolean passwordReset, String privacyContact) {}

    public record ForgotPasswordRequest(@NotBlank @Email @Size(max = 254) String email) {}

    /** «Mi cuenta». phone es el de la empresa activa; hasPassword false = cuenta vieja que solo usa Google. */
    public record AccountResponse(String email, String firstName, String lastName, String phone, boolean hasPassword,
                                  boolean emailEditable, java.time.Instant erasureRequestedAt) {}

    /** Pedir que se borren los datos propios, con la contraseña. */
    public record ErasureRequest(@NotBlank @Size(max = 200) String password) {}

    /** Corregir el correo propio mientras no esté confirmado, con la contraseña. */
    public record ChangeEmailRequest(@NotBlank @Email @Size(max = 254) String email, @NotBlank @Size(max = 200) String password) {}

    public record AccountRequest(
            @NotBlank @Size(max = 100) String firstName,
            @NotBlank @Size(max = 100) String lastName,
            @Size(max = 40) @Pattern(regexp = "^[0-9+()\\-\\s]*$", message = "Teléfono inválido") String phone) {}

    public record ChangePasswordRequest(
            @NotBlank @Size(max = 200) String currentPassword,
            @NotBlank @MaxBytes(72) @Size(min = 8, max = 72, message = "La contraseña debe tener entre 8 y 72 caracteres")
            String newPassword) {}

    /** Pasar el rol de dueño: a qué encargado, confirmando con la contraseña propia. */
    public record TransferOwnershipRequest(@NotNull Long membershipId, @NotBlank @Size(max = 200) String password) {}

    public record CompanyOption(Long companyId, String name, Role role) {}

    public record MeResponse(Long userId, String email, String firstName, String lastName,
                             Long companyId, String companyName, Role role, List<CompanyOption> companies,
                             /** Falta confirmar el correo (solo si el servidor puede mandar el enlace). */
                             boolean verifyEmail) {}

    /** sent false = ya se mandó hace un rato, se llegó al tope de hoy o el correo ya estaba confirmado. */
    public record VerificationSent(boolean sent) {}
}
