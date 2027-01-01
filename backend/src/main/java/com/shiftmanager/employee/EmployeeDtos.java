package com.shiftmanager.employee;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

public final class EmployeeDtos {
    private EmployeeDtos() {}

    /** ACTIVE: puede ingresar · INVITED: aún no aceptó la invitación · INACTIVE: dado de baja. */
    public enum EmployeeStatus { ACTIVE, INVITED, INACTIVE }

    public record EmployeeResponse(
            Long id, Long userId, String email, String firstName, String lastName, Role role, EmployeeStatus status,
            String employeeCode, String position, String phone, LocalDate hireDate, BigDecimal weeklyHours,
            String notes, Instant createdAt, boolean namesEditable,
            Long branchId, String branchName, boolean floater, StaffType staffType,
            Instant erasureRequestedAt, boolean erased) {}

    public record WorkData(
            @Size(max = 40) String employeeCode,
            @Size(max = 100) String position,
            @Size(max = 40) @Pattern(regexp = "^[0-9+()\\-\\s]*$", message = "Teléfono inválido") String phone,
            @PastOrPresent(message = "La fecha de ingreso no puede ser futura") LocalDate hireDate,
            @DecimalMin(value = "0", message = "No puede ser negativo")
            @DecimalMax(value = "168", message = "Una semana tiene 168 horas")
            @Digits(integer = 3, fraction = 2) BigDecimal weeklyHours,
            @Size(max = 2000) String notes,
            Boolean floater,
            /** Si falta, se deduce de floater (compatibilidad). */
            StaffType staffType) {
        public StaffType type() {
            return staffType != null ? staffType : Boolean.TRUE.equals(floater) ? StaffType.FLOATER : StaffType.REGULAR;
        }
    }

    public record CreateEmployeeRequest(
            @NotBlank @Size(max = 100) String firstName,
            @NotBlank @Size(max = 100) String lastName,
            @NotBlank @Email @Size(max = 254) String email,
            Role role,
            @jakarta.validation.Valid WorkData work,
            Long branchId) {}

    public record UpdateEmployeeRequest(
            @NotBlank @Size(max = 100) String firstName,
            @NotBlank @Size(max = 100) String lastName,
            @NotNull Role role,
            @jakarta.validation.Valid WorkData work) {}

    /** inviteUrl solo se devuelve en el momento de generarla: el token no se puede recuperar después. */
    /** emailed: además del enlace, se envió por correo (el servidor tiene el correo configurado). */
    /** Por qué la invitación no salió por correo: sin correo en el servidor, el dueño no confirmó el suyo, o tope del día. */
    public enum NotEmailed { MAIL_OFF, OWNER_UNVERIFIED, DAILY_LIMIT }

    /** Corregir el correo de alguien que todavía no aceptó la invitación. */
    public record InviteEmailRequest(@NotBlank @Email @Size(max = 254) String email) {}

    public record InvitationLink(String inviteUrl, Instant expiresAt, boolean emailed, NotEmailed notEmailed) {}

    public record CreateEmployeeResponse(EmployeeResponse employee, InvitationLink invitation) {}

    public record HistoryEntry(Instant at, String action, String actorName, String details) {}
}
