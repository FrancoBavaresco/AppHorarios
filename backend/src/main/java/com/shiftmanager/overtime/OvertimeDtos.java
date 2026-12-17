package com.shiftmanager.overtime;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;

public final class OvertimeDtos {
    private OvertimeDtos() {}

    /** Pedido del empleado (membershipId se ignora) o carga directa del encargado (membershipId obligatorio). */
    public record OvertimeRequest(Long membershipId, Long branchId, @NotNull LocalDate workDate,
                                  @NotNull LocalTime startTime, @NotNull LocalTime endTime,
                                  @Size(max = 500) String reason) {}

    public record ReviewRequest(@Size(max = 500) String comment) {}

    public record OvertimeResponse(Long id, Long membershipId, String employeeName, Long branchId, String branchName,
                                   LocalDate workDate, LocalTime startTime, LocalTime endTime, boolean overnight,
                                   double hours, String reason, String status, String source, String createdByName,
                                   Instant createdAt, String reviewedByName, Instant reviewedAt, String reviewComment,
                                   boolean canCancel, boolean canReview) {}
}
