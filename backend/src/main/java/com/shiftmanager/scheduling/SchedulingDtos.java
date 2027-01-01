package com.shiftmanager.scheduling;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.time.*;
import java.util.List;

public final class SchedulingDtos {
    private SchedulingDtos() {}

    // ---------------------------------------------------------------- tipos de turno

    /** defaultBreakStart/defaultBreakEnd: solo en tipos cortados (salida del 1.er tramo y entrada del 2.º). */
    public record ShiftTypeResponse(Long id, String name, String color, LocalTime defaultStart, LocalTime defaultEnd,
                                    boolean dayOff, boolean active, LocalTime defaultBreakStart, LocalTime defaultBreakEnd) {
        public static ShiftTypeResponse from(ShiftType t) {
            return new ShiftTypeResponse(t.getId(), t.getName(), t.getColor(), t.getDefaultStart(), t.getDefaultEnd(),
                    t.isDayOff(), t.isActive(), t.getDefaultBreakStart(), t.getDefaultBreakEnd());
        }
    }

    public record ShiftTypeRequest(
            @NotBlank @Size(max = 60) String name,
            @NotBlank @Pattern(regexp = "^#[0-9a-fA-F]{6}$", message = "Color inválido (#RRGGBB)") String color,
            LocalTime defaultStart,
            LocalTime defaultEnd,
            boolean dayOff,
            Boolean active,
            LocalTime defaultBreakStart,
            LocalTime defaultBreakEnd) {}

    // ---------------------------------------------------------------- calendarios

    public record ScheduleSummary(Long id, Long branchId, String branchName, int year, int month, Schedule.Status status, int currentVersion,
                                  Instant publishedAt) {
        public static ScheduleSummary from(Schedule s) {
            return new ScheduleSummary(s.getId(), s.getBranch().getId(), s.getBranch().getName(), s.period().getYear(), s.period().getMonthValue(), s.getStatus(),
                    s.getCurrentVersion(), s.getPublishedAt());
        }
    }

    public record CreateScheduleRequest(
            Long branchId,
            @NotNull @Min(2000) @Max(2100) Integer year,
            @NotNull @Min(1) @Max(12) Integer month,
            boolean copyPreviousMonth) {}

    public record CreateScheduleResponse(ScheduleSummary schedule, CopyResult copied) {}

    /** floater: franquero; otherBranch: sucursal base si es de otra; staffType: tipo (franquero, refuerzo, a prueba). */
    public record PlanEmployee(Long membershipId, String firstName, String lastName, String position,
                               java.math.BigDecimal weeklyHours, boolean active, boolean floater, String otherBranch,
                               com.shiftmanager.employee.StaffType staffType) {
        /** Nombre con la etiqueta del tipo, para exportaciones. */
        public String labeledName() {
            return lastName + ", " + firstName + (staffType != null && staffType.label() != null ? " (" + staffType.label().toLowerCase() + ")" : "");
        }
    }

    /** Turno del mismo empleado en otra sucursal (para no planificarlo dos veces). */
    public record ExternalShift(Long membershipId, LocalDate workDate, String branchName, LocalTime startTime,
                                LocalTime endTime, boolean dayOff, LocalTime breakStart, LocalTime breakEnd) {}

    public record ScheduleDetail(ScheduleSummary schedule, String timeZone, List<ShiftResponse> shifts,
                                 List<PlanEmployee> employees, List<ShiftTypeResponse> shiftTypes,
                                 List<ExternalShift> elsewhere,
                                 /** Personal que rota (franqueros, refuerzos, a prueba) sin fila todavía: se puede agregar a la planilla. */
                                 List<PlanEmployee> candidates,
                                 /** Vacaciones aprobadas de las personas de la planilla que tocan el mes. */
                                 List<com.shiftmanager.vacation.VacationDtos.VacationRange> vacations,
                                 /** Faltas y licencias confirmadas que tocan el mes. */
                                 List<com.shiftmanager.absence.AbsenceDtos.AbsenceRange> absences,
                                 /** Horario de apertura de la sucursal (null = sin definir). */
                                 com.shiftmanager.branch.OpeningPlan openingHours,
                                 /** Horarios anteriores: los días pasados se muestran y corrigen con el que regía. */
                                 List<com.shiftmanager.branch.OpeningPlan.Past> openingHistory,
                                 /** Temporadas y festivos de la empresa que rigen en la sucursal. */
                                 List<com.shiftmanager.branch.OpeningPlan.Season> specialSeasons) {}

    // ---------------------------------------------------------------- turnos

    /**
     * startTime/endTime en hora local de la empresa. Si endTime <= startTime el turno termina al día siguiente.
     * Si se indica un tipo de turno y no se envían horas, se usan las del tipo. Sin membershipId = vacante.
     * Horario cortado: breakStart (salida del 1.er tramo) y breakEnd (entrada del 2.º); sin ellos el turno es corrido.
     */
    public record ShiftRequest(
            Long membershipId,
            @NotNull LocalDate workDate,
            Long shiftTypeId,
            LocalTime startTime,
            LocalTime endTime,
            boolean dayOff,
            @Size(max = 500) String notes,
            LocalTime breakStart,
            LocalTime breakEnd) {}

    public record ShiftResponse(Long id, Long membershipId, String employeeName, LocalDate workDate, Long shiftTypeId,
                                LocalTime startTime, LocalTime endTime, boolean overnight, double hours,
                                boolean dayOff, Shift.Status status, String notes, Instant startsAt, Instant endsAt,
                                LocalTime breakStart, LocalTime breakEnd) {
        public static ShiftResponse from(Shift s, ZoneId zone) {
            var m = s.getMembership();
            LocalTime start = null, end = null;
            boolean overnight = false;
            if (!s.isDayOff()) {
                ZonedDateTime zs = s.getStartsAt().atZone(zone), ze = s.getEndsAt().atZone(zone);
                start = zs.toLocalTime();
                end = ze.toLocalTime();
                overnight = ze.toLocalDate().isAfter(s.getWorkDate());
            }
            double hours = s.duration().toMinutes() / 60.0;
            return new ShiftResponse(s.getId(), m == null ? null : m.getId(),
                    m == null ? null : m.getUser().getFirstName() + " " + m.getUser().getLastName(),
                    s.getWorkDate(), s.getShiftType() == null ? null : s.getShiftType().getId(), start, end, overnight,
                    hours, s.isDayOff(), s.getStatus(), s.getNotes(), s.getStartsAt(), s.getEndsAt(),
                    SplitTimes.local(s.getBreakStartsAt(), zone), SplitTimes.local(s.getBreakEndsAt(), zone));
        }
    }

    /**
     * Copia los turnos de [sourceFrom, sourceTo] a partir de targetFrom, conservando el desplazamiento de días.
     * sourceBranchId: sucursal de origen (por defecto la del calendario). Desde otra sucursal se copian como vacantes.
     */
    public record CopyRequest(@NotNull LocalDate sourceFrom, @NotNull LocalDate sourceTo, @NotNull LocalDate targetFrom,
                              Long sourceBranchId) {}

    public record CopyResult(int created, int skipped, List<String> skippedReasons) {}

    /** Un cambio dentro de un lote: shiftId null = alta; delete = quitar ese turno; si no, modificarlo con shift. */
    public record BatchItem(Long shiftId, boolean delete, @Valid ShiftRequest shift) {}

    public record BatchRequest(@NotNull @Size(min = 1, max = 500) List<@Valid BatchItem> items) {}

    public record BatchResult(int applied, int skipped, List<String> skippedReasons) {}

    // ---------------------------------------------------------------- publicación e historial

    public record PublishRequest(@Size(max = 500) String summary) {}

    public record VersionSummary(int versionNumber, Instant publishedAt, String publishedBy, String changeSummary) {}

    public record BranchHistoryEntry(Instant at, String action, String actorName, String details, Long scheduleId,
                                     String scheduleLabel) {}

    public record VersionDetail(VersionSummary version, List<ShiftResponse> shifts) {}

    // ---------------------------------------------------------------- alertas de planificación

    public enum Severity { ERROR, WARNING, INFO }

    public record Issue(Severity severity, String code, String message, Long membershipId, LocalDate date) {}
}
