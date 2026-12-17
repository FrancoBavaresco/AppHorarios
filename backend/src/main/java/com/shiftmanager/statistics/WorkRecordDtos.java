package com.shiftmanager.statistics;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

public final class WorkRecordDtos {
    private WorkRecordDtos() {}

    /**
     * Con shiftId: registra el turno publicado (sin horas ⇒ las programadas). Sin shiftId: horas sueltas de
     * membershipId en workDate (branchId opcional: si falta, la sucursal base de ese día).
     */
    public record WorkRecordRequest(Long shiftId, Long membershipId, Long branchId, LocalDate workDate,
                                    LocalTime startTime, LocalTime endTime, @Size(max = 500) String notes) {}

    public record WorkRecordUpdate(LocalTime startTime, LocalTime endTime, @Size(max = 500) String notes) {}

    /** Confirma varios turnos como trabajados según lo programado. */
    public record ConfirmRequest(@NotEmpty @Size(max = 500) List<Long> shiftIds) {}

    public record ConfirmResult(int created, int skipped) {}

    public record WorkRecordResponse(Long id, Long shiftId, Long membershipId, String employeeName, Long branchId,
                                     String branchName, LocalDate workDate, LocalTime startTime, LocalTime endTime,
                                     boolean overnight, double hours, String notes, String recordedByName, Instant createdAt) {}

    /** Turno publicado ya ocurrido, con su registro (si lo tiene). */
    public record SheetRow(Long shiftId, Long membershipId, String employeeName, Long branchId, String branchName,
                           LocalDate workDate, LocalTime startTime, LocalTime endTime, boolean overnight,
                           double scheduledHours, WorkRecordResponse record) {}

    public record SheetTotals(double scheduledHours, double workedHours, int shifts, int recorded, int pending) {}

    public record WorkSheet(LocalDate from, LocalDate to, List<SheetRow> rows, List<WorkRecordResponse> extra, SheetTotals totals) {}
}
