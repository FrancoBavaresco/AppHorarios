package com.shiftmanager.absence;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.time.LocalDate;

public final class AbsenceDtos {
    private AbsenceDtos() {}

    /** Aviso del empleado: «no voy a poder ir». */
    public record ReportRequest(@NotNull Absence.Kind kind, @NotNull LocalDate startsOn, @NotNull LocalDate endsOn,
                                @Size(max = 500) String note) {}

    /** Registro del encargado. membershipId solo al crear. freeShifts: dejar vacantes los turnos que no empezaron. overVacation: descontar esos días de las vacaciones aprobadas. */
    public record RecordRequest(Long membershipId, @NotNull Absence.Kind kind, @NotNull LocalDate startsOn, @NotNull LocalDate endsOn,
                                @Size(max = 500) String note, boolean freeShifts, boolean overVacation) {}

    public record ReviewRequest(@Size(max = 500) String comment, boolean freeShifts, boolean overVacation) {}

    /** shiftsInRange: turnos sin empezar que la persona todavía tiene esos días (solo para el encargado). */
    public record AbsenceResponse(Long id, Long membershipId, String employeeName, Long branchId, String branchName, String kind,
                                  LocalDate startsOn, LocalDate endsOn, long days, String status, String note, String reviewComment,
                                  String reviewedByName, Instant createdAt, int shiftsInRange) {}

    /** Días que una persona no está (planilla del encargado). */
    public record AbsenceRange(Long membershipId, LocalDate startsOn, LocalDate endsOn, String kind) {}
}
