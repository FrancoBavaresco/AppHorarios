package com.shiftmanager.statistics;

import jakarta.validation.constraints.NotBlank;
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

    /** source: MANUAL, IMPORT o CLOCK. open: fichaje con entrada y sin salida (endTime null, 0 horas). */
    public record WorkRecordResponse(Long id, Long shiftId, Long membershipId, String employeeName, Long branchId,
                                     String branchName, LocalDate workDate, LocalTime startTime, LocalTime endTime,
                                     boolean overnight, double hours, String notes, String recordedByName, Instant createdAt,
                                     String source, boolean open, int segment) {}

    /**
     * Comparación del turno programado con lo registrado. status: NO_RECORD, ABSENT (falta o licencia confirmada), OPEN, ON_TIME o IRREGULAR (llegó tarde o se
     * fue antes más allá de la tolerancia). Los minutos son los de diferencia (0 si llegó antes o se quedó después).
     */
    public record Attendance(String status, int lateMinutes, int earlyLeaveMinutes) {}

    /** Turno publicado ya empezado, con su registro (si lo tiene). */
    public record SheetRow(Long shiftId, Long membershipId, String employeeName, Long branchId, String branchName,
                           LocalDate workDate, LocalTime startTime, LocalTime endTime, boolean overnight,
                           double scheduledHours, WorkRecordResponse record, Attendance attendance,
                           LocalTime breakStart, LocalTime breakEnd, WorkRecordResponse secondRecord) {}

    public record SheetTotals(double scheduledHours, double workedHours, int shifts, int recorded, int pending, int absent,
                              int late, int earlyLeave, int open, int toleranceMinutes) {}

    public record WorkSheet(LocalDate from, LocalDate to, List<SheetRow> rows, List<WorkRecordResponse> extra, SheetTotals totals) {}

    // ------------------------------------------------------------------ fichajes

    /** Turno de hoy al que se asociaría (o se asoció) el fichaje. */
    /** segment: tramo que corresponde ahora (2 = segundo tramo de un horario cortado). */
    public record ClockShift(Long shiftId, LocalDate workDate, LocalTime startTime, LocalTime endTime, boolean overnight, String branchName,
                             LocalTime breakStart, LocalTime breakEnd, int segment) {}

    /** Estado de fichaje de la persona: fichaje abierto (si lo hay) y el turno que corresponde ahora. */
    public record ClockStatus(WorkRecordResponse open, ClockShift shift, Instant now) {}

    /**
     * Archivo de fichajes como texto CSV (separado por coma o punto y coma), con encabezado
     * email, fecha, entrada, salida y opcionalmente nota. Fecha AAAA-MM-DD o DD/MM/AAAA; horas HH:MM.
     */
    public record ImportRequest(@NotBlank @Size(max = 1_000_000) String content) {}

    public record ImportError(int line, String message) {}

    public record ImportResult(int created, int linked, List<ImportError> errors) {}
}
