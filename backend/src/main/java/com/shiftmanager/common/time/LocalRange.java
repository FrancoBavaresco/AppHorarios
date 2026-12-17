package com.shiftmanager.common.time;

import com.shiftmanager.common.error.InvalidRequestException;

import java.time.*;

/**
 * Franja horaria cargada como horas locales de un día de trabajo en la zona de la empresa.
 * Si la hora de fin es menor o igual a la de inicio, termina al día siguiente (franja nocturna).
 */
public record LocalRange(Instant start, Instant end) {
    public static final Duration MAX = Duration.ofHours(16);

    public static LocalRange of(LocalDate date, LocalTime start, LocalTime end, ZoneId zone) {
        if (date == null || start == null || end == null) throw new InvalidRequestException("Indicá fecha, hora de inicio y de fin.");
        LocalDate endDate = end.isAfter(start) ? date : date.plusDays(1);
        LocalRange r = new LocalRange(ZonedDateTime.of(date, start, zone).toInstant(), ZonedDateTime.of(endDate, end, zone).toInstant());
        if (r.duration().compareTo(MAX) > 0) throw new InvalidRequestException("La franja no puede superar las 16 horas.");
        return r;
    }

    public Duration duration() { return Duration.between(start, end); }

    public static double hours(Instant start, Instant end) {
        return Math.round(Duration.between(start, end).toMinutes() / 6.0) / 10.0;
    }
}
