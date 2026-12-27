package com.shiftmanager.vacation;

import jakarta.validation.constraints.*;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class VacationDtos {
    private VacationDtos() {}

    public record PeriodRequest(Long branchId, @NotBlank @Size(max = 100) String name, @NotNull LocalDate startsOn,
                                @NotNull LocalDate endsOn, @Min(1) @Max(365) Integer minDays, @Min(1) @Max(365) Integer maxDays) {}

    public record PeriodResponse(Long id, Long branchId, String branchName, String name, LocalDate startsOn, LocalDate endsOn,
                                 Integer minDays, Integer maxDays, boolean active) {
        static PeriodResponse from(VacationPeriod p) {
            return new PeriodResponse(p.getId(), p.getBranch() == null ? null : p.getBranch().getId(),
                    p.getBranch() == null ? null : p.getBranch().getName(), p.getName(), p.getStartsOn(), p.getEndsOn(),
                    p.getMinDays(), p.getMaxDays(), p.isActive());
        }
    }

    public record CreateRequest(@NotNull Long periodId, @NotNull LocalDate startsOn, @NotNull LocalDate endsOn,
                                @Size(max = 500) String note) {}

    /** freeShifts: al aprobar, dejar vacantes los turnos que la persona ya tenía esos días. */
    public record ReviewRequest(@Size(max = 500) String comment, boolean freeShifts) {}

    public record CapacityRequest(@NotNull @Min(1) @Max(50) Integer maxOnVacation) {}

    public record CapacityResponse(Long branchId, String branchName, int maxOnVacation) {}

    /**
     * Pedido de vacaciones. shiftsInRange: turnos sin empezar que la persona ya tiene esos días (solo para el encargado, para
     * avisar antes de aprobar).
     */
    public record VacationResponse(Long id, Long membershipId, String employeeName, Long branchId, String branchName,
                                   Long periodId, String periodName, LocalDate startsOn, LocalDate endsOn, long days,
                                   String status, String note, String reviewComment, String reviewedByName,
                                   Instant reviewedAt, Instant createdAt, int shiftsInRange) {}

    /** Días ya ocupados en la sucursal (sin nombres: el empleado no ve de quién son). */
    public record Occupied(LocalDate startsOn, LocalDate endsOn, String status, boolean mine) {}

    /** Lo que necesita el empleado para pedir: períodos abiertos para su sucursal, lugares ocupados y el cupo. */
    public record Board(Long branchId, String branchName, int maxOnVacation, List<PeriodResponse> periods,
                        List<Occupied> occupied) {}

    /** Vacaciones aprobadas de una persona (planilla del encargado). */
    public record VacationRange(Long membershipId, LocalDate startsOn, LocalDate endsOn) {}
}
