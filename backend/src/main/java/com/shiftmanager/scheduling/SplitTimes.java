package com.shiftmanager.scheduling;

import com.shiftmanager.common.error.InvalidRequestException;

import java.time.*;

/** Horas de un turno (corrido o cortado) en el día de planificación: cada hora es la siguiente después de la anterior. */
public final class SplitTimes {
    private SplitTimes() {}

    /** Instantes de inicio, salida 1, entrada 2 y fin. Una hora menor o igual que la anterior cae al día siguiente. */
    public record Instants(Instant start, Instant breakStart, Instant breakEnd, Instant end) {}

    public static Instants resolve(LocalDate date, LocalTime start, LocalTime breakStart, LocalTime breakEnd, LocalTime end,
                                   ZoneId zone) {
        order(start, breakStart, breakEnd, end);
        LocalDateTime s = date.atTime(start);
        LocalDateTime b1 = next(s, breakStart), b2 = next(b1, breakEnd), e = next(b2, end);
        return new Instants(s.atZone(zone).toInstant(), b1.atZone(zone).toInstant(), b2.atZone(zone).toInstant(),
                e.atZone(zone).toInstant());
    }

    /** Valida que las cuatro horas avancen y que el turno completo no pase de 24 h. */
    public static void order(LocalTime start, LocalTime breakStart, LocalTime breakEnd, LocalTime end) {
        if (start.equals(breakStart) || breakStart.equals(breakEnd) || breakEnd.equals(end)) {
            throw new InvalidRequestException("En un horario cortado cada tramo y la pausa tienen que durar algo.");
        }
        LocalDateTime s = LocalDate.EPOCH.atTime(start);
        LocalDateTime e = next(next(next(s, breakStart), breakEnd), end);
        if (Duration.between(s, e).compareTo(Duration.ofHours(24)) >= 0) {
            throw new InvalidRequestException("Revisá el horario cortado: los tramos tienen que ir en orden (entrada 1, salida 1, entrada 2, salida 2).");
        }
    }

    private static LocalDateTime next(LocalDateTime after, LocalTime t) {
        LocalDateTime c = after.toLocalDate().atTime(t);
        return c.isAfter(after) ? c : c.plusDays(1);
    }

    public static LocalTime local(Instant i, ZoneId zone) {
        return i == null ? null : i.atZone(zone).toLocalTime();
    }
}
