package com.shiftmanager.branch;

import com.shiftmanager.common.error.InvalidRequestException;
import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Horario de apertura de una sucursal: una semana tipo (lunes a domingo, null = cerrado) y temporadas que se repiten
 * todos los años y la reemplazan. Un cierre gana siempre; si no, entre dos temporadas que se pisan gana la más corta (una fecha especial dentro del verano).
 * {@code week} null = la sucursal no definió su horario: abierta siempre, salvo los cierres (lo arma {@link Branch}).
 * Se guarda como JSON en {@code branches.opening_hours} y {@code opening_templates.plan}. Horas locales de la empresa.
 */
public record OpeningPlan(@NotNull @Size(min = 7, max = 7) List<@Valid Hours> week,
                          @NotNull @Size(max = 40) List<@NotNull @Valid Season> seasons) {
    private static final String TIME = "([01]\\d|2[0-3]):[0-5]\\d";
    static final String MONTH_DAY = "\\d{2}-\\d{2}";
    private static final Hours ALL_DAY = new Hours("00:00", "00:00");
    private static final String[] DAYS = {"lu", "ma", "mi", "ju", "vi", "sá", "do"};

    /** Si el cierre es menor o igual que la apertura, cierra al día siguiente (iguales = abierto las 24 h). */
    public record Hours(@NotNull @Pattern(regexp = TIME, message = "Indicá la hora de apertura.") String open,
                        @NotNull @Pattern(regexp = TIME, message = "Indicá la hora de cierre.") String close) {
        String label() {
            return open.equals(close) ? "las 24 horas" : "de " + open + " a " + close;
        }
    }

    /**
     * Del {@code from} al {@code to} inclusive, en formato MM-dd; puede pasar de un año al otro (12-21 a 03-20).
     * {@code year} = solo ese año (el de {@code from}); null = todos los años.
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Season(@NotBlank @Size(max = 60) String name,
                         @NotNull @Pattern(regexp = MONTH_DAY) String from,
                         @NotNull @Pattern(regexp = MONTH_DAY) String to,
                         @NotNull @Size(min = 7, max = 7) List<@Valid Hours> week,
                         @Min(2000) @Max(2100) Integer year) {
        public Season(String name, String from, String to, List<Hours> week) { this(name, from, to, week, null); }

        boolean closed() { return week.stream().allMatch(Objects::isNull); }

        boolean covers(LocalDate date) {
            if (year != null) {
                LocalDate start = monthDay(from).atYear(year), end = monthDay(to).atYear(year);
                return !date.isBefore(start) && !date.isAfter(end.isBefore(start) ? end.plusYears(1) : end);
            }
            MonthDay d = MonthDay.from(date), a = monthDay(from), b = monthDay(to);
            return a.isAfter(b) ? !d.isBefore(a) || !d.isAfter(b) : !d.isBefore(a) && !d.isAfter(b);
        }

        void check() {
            checkDates();
            if (length() > 1) open(week, "«" + name + "»"); // un solo día puede ser «cerrado»
        }

        void checkDates() {
            try {
                monthDay(from);
                monthDay(to);
            } catch (DateTimeException e) {
                throw new InvalidRequestException("Revisá las fechas de «" + name + "».");
            }
        }

        int length() {
            int a = monthDay(from).atYear(2000).getDayOfYear(), b = monthDay(to).atYear(2000).getDayOfYear();
            return b >= a ? b - a + 1 : 366 - a + 1 + b;
        }
    }

    /** Horario que rigió hasta ese día inclusive (plan null = no había horario definido). */
    public record Past(String until, OpeningPlan plan) {}

    /** Lo que Bean Validation no alcanza a ver: fechas que existen y al menos un día abierto en cada semana. */
    public void check() {
        open(week, "El horario habitual");
        seasons.forEach(Season::check);
    }

    private static void open(List<Hours> week, String what) {
        if (week.stream().allMatch(Objects::isNull)) throw new InvalidRequestException(what + " necesita al menos un día abierto.");
    }

    private Season seasonOn(LocalDate date) {
        Season best = null;
        for (Season s : seasons) {
            if (!s.covers(date)) continue;
            // Un cierre manda siempre (un festivo de un día no abre un local cerrado por refacción); si no, la más corta
            if (best == null || (s.closed() == best.closed() ? s.length() < best.length() : s.closed())) best = s;
        }
        return best;
    }

    /** Horario de ese día, o null si está cerrado. */
    public Hours on(LocalDate date) {
        Season s = seasonOn(date);
        if (s == null && week == null) return ALL_DAY;
        return (s == null ? week : s.week()).get(date.getDayOfWeek().getValue() - 1);
    }

    /**
     * ¿El local está abierto durante todo el tramo? Mira también la noche anterior (abierto hasta la 01:00) y une los
     * horarios que se tocan (un local de 24 h admite turnos que cruzan la medianoche).
     */
    public boolean allows(LocalDateTime from, LocalDateTime to) {
        LocalDateTime start = null, end = null;
        for (LocalDate d = from.toLocalDate().minusDays(1); !d.isAfter(to.toLocalDate()); d = d.plusDays(1)) {
            Hours h = on(d);
            if (h == null) continue;
            LocalTime open = LocalTime.parse(h.open()), close = LocalTime.parse(h.close());
            LocalDateTime a = d.atTime(open), b = (close.isAfter(open) ? d : d.plusDays(1)).atTime(close);
            if (start == null || a.isAfter(end)) {
                start = a;
                end = b;
            } else if (b.isAfter(end)) {
                end = b;
            }
            if (!from.isBefore(start) && !to.isAfter(end)) return true;
        }
        return false;
    }

    /** «abre de 09:00 a 01:00 (Verano)» o «está cerrada». */
    public String describe(LocalDate date) {
        Season s = seasonOn(date);
        Hours h = on(date);
        if (s == null && week == null) return "está cerrada al día siguiente"; // solo un cierre puede dejar afuera el turno
        return (h == null ? "está cerrada" : "abre " + h.label()) + (s == null ? "" : " (" + s.name() + ")");
    }

    /** Resumen para el historial y la lista de predefinidos. */
    public String summary() {
        StringBuilder out = new StringBuilder(week == null ? "sin horario" : summary(week));
        for (Season s : seasons) {
            out.append(" · ").append(s.name()).append(" (").append(dayMonth(s.from())).append(s.from().equals(s.to()) ? "" : " al " + dayMonth(s.to()))
                    .append(s.year() == null ? "" : " de " + s.year())
                    .append("): ").append(summary(s.week()));
        }
        return out.toString();
    }

    private static String summary(List<Hours> week) {
        if (week.stream().allMatch(Objects::isNull)) return "cerrado";
        List<String> parts = new ArrayList<>();
        for (int i = 0; i < 7; ) {
            int j = i;
            while (j < 6 && Objects.equals(week.get(j + 1), week.get(i))) j++;
            String days = i == 0 && j == 6 ? "todos los días" : i == j ? DAYS[i] : DAYS[i] + " a " + DAYS[j];
            parts.add(days + " " + (week.get(i) == null ? "cerrado" : week.get(i).label()));
            i = j + 1;
        }
        return String.join(", ", parts);
    }

    private static MonthDay monthDay(String s) { return MonthDay.parse("--" + s); }

    private static String dayMonth(String s) { return s.substring(3) + "/" + s.substring(0, 2); }
}
