package com.shiftmanager.scheduling;

import jakarta.validation.constraints.*;

import java.time.*;
import java.util.List;

public final class SchedulingDtos {
    private SchedulingDtos() {}

    // ---------------------------------------------------------------- tipos de turno

    public record ShiftTypeResponse(Long id, String name, String color, LocalTime defaultStart, LocalTime defaultEnd,
                                    boolean dayOff, boolean active) {
        public static ShiftTypeResponse from(ShiftType t) {
            return new ShiftTypeResponse(t.getId(), t.getName(), t.getColor(), t.getDefaultStart(), t.getDefaultEnd(),
                    t.isDayOff(), t.isActive());
        }
    }

    public record ShiftTypeRequest(
            @NotBlank @Size(max = 60) String name,
            @NotBlank @Pattern(regexp = "^#[0-9a-fA-F]{6}$", message = "Color inválido (#RRGGBB)") String color,
            LocalTime defaultStart,
            LocalTime defaultEnd,
            boolean dayOff,
            Boolean active) {}

    // ---------------------------------------------------------------- calendarios

    public record ScheduleSummary(Long id, int year, int month, Schedule.Status status, int currentVersion,
                                  Instant publishedAt) {
        public static ScheduleSummary from(Schedule s) {
            return new ScheduleSummary(s.getId(), s.period().getYear(), s.period().getMonthValue(), s.getStatus(),
                    s.getCurrentVersion(), s.getPublishedAt());
        }
    }

    public record CreateScheduleRequest(
            @NotNull @Min(2000) @Max(2100) Integer year,
            @NotNull @Min(1) @Max(12) Integer month,
            boolean copyPreviousMonth) {}

    public record CreateScheduleResponse(ScheduleSummary schedule, CopyResult copied) {}

    public record PlanEmployee(Long membershipId, String firstName, String lastName, String position,
                               java.math.BigDecimal weeklyHours, boolean active) {}

    public record ScheduleDetail(ScheduleSummary schedule, String timeZone, List<ShiftResponse> shifts,
                                 List<PlanEmployee> employees, List<ShiftTypeResponse> shiftTypes) {}

    // ---------------------------------------------------------------- turnos

    /**
     * startTime/endTime en hora local de la empresa. Si endTime <= startTime el turno termina al día siguiente.
     * Si se indica un tipo de turno y no se envían horas, se usan las del tipo.
     */
    public record ShiftRequest(
            @NotNull Long membershipId,
            @NotNull LocalDate workDate,
            Long shiftTypeId,
            LocalTime startTime,
            LocalTime endTime,
            boolean dayOff,
            @Size(max = 500) String notes) {}

    public record ShiftResponse(Long id, Long membershipId, String employeeName, LocalDate workDate, Long shiftTypeId,
                                LocalTime startTime, LocalTime endTime, boolean overnight, double hours,
                                boolean dayOff, Shift.Status status, String notes, Instant startsAt, Instant endsAt) {
        public static ShiftResponse from(Shift s, ZoneId zone) {
            var u = s.getMembership().getUser();
            LocalTime start = null, end = null;
            boolean overnight = false;
            if (!s.isDayOff()) {
                ZonedDateTime zs = s.getStartsAt().atZone(zone), ze = s.getEndsAt().atZone(zone);
                start = zs.toLocalTime();
                end = ze.toLocalTime();
                overnight = ze.toLocalDate().isAfter(s.getWorkDate());
            }
            double hours = s.duration().toMinutes() / 60.0;
            return new ShiftResponse(s.getId(), s.getMembership().getId(), u.getFirstName() + " " + u.getLastName(),
                    s.getWorkDate(), s.getShiftType() == null ? null : s.getShiftType().getId(), start, end, overnight,
                    hours, s.isDayOff(), s.getStatus(), s.getNotes(), s.getStartsAt(), s.getEndsAt());
        }
    }

    /** Copia los turnos de [sourceFrom, sourceTo] a partir de targetFrom, conservando el desplazamiento de días. */
    public record CopyRequest(@NotNull LocalDate sourceFrom, @NotNull LocalDate sourceTo, @NotNull LocalDate targetFrom) {}

    public record CopyResult(int created, int skipped, List<String> skippedReasons) {}

    // ---------------------------------------------------------------- publicación e historial

    public record PublishRequest(@Size(max = 500) String summary) {}

    public record VersionSummary(int versionNumber, Instant publishedAt, String publishedBy, String changeSummary) {}

    public record VersionDetail(VersionSummary version, List<ShiftResponse> shifts) {}

    // ---------------------------------------------------------------- alertas de planificación

    public enum Severity { ERROR, WARNING, INFO }

    public record Issue(Severity severity, String code, String message, Long membershipId, LocalDate date) {}
}
