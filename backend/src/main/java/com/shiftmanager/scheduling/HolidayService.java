package com.shiftmanager.scheduling;

import com.shiftmanager.common.error.InvalidRequestException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.http.HttpClient;
import java.sql.Date;
import java.time.*;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Feriados nacionales de Argentina, solo para resaltarlos en los calendarios.
 * <p>
 * Los trasladables y los días puente cambian cada año por decreto, así que no se calculan: se bajan de un servicio
 * público con el calendario oficial ({@code app.holidays.url}), se guardan y se renuevan una vez por semana. Al
 * servicio solo se le pide el año (ningún dato de empresas ni personas). Si no responde y no hay nada guardado, se usan
 * los feriados que no se mueven y los que dependen de la Pascua (Carnaval y Viernes Santo).
 */
@Service
public class HolidayService {
    public record Holiday(LocalDate date, String name) {}

    static final String COUNTRY = "AR";
    private static final Duration REFRESH = Duration.ofDays(7);
    /** Tras un intento fallido, no reintentar el mismo año antes de este plazo. */
    private static final Duration RETRY_AFTER = Duration.ofHours(1);
    private static final int MAX_DAYS = 400;
    private static final Logger log = LoggerFactory.getLogger(HolidayService.class);

    private final JdbcTemplate db;
    private final TransactionTemplate tx;
    private final JsonMapper json;
    private final boolean fetch;
    private final String url;
    private final RestClient http;
    private final Map<Integer, Instant> lastAttempt = new ConcurrentHashMap<>();

    public HolidayService(JdbcTemplate db, TransactionTemplate tx, JsonMapper json,
                          @Value("${app.holidays.fetch:true}") boolean fetch,
                          @Value("${app.holidays.url:https://api.argentinadatos.com/v1/feriados/{year}}") String url) {
        this.db = db;
        this.tx = tx;
        this.json = json;
        this.fetch = fetch;
        this.url = url;
        var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build());
        factory.setReadTimeout(Duration.ofSeconds(6));
        this.http = RestClient.builder().requestFactory(factory).build();
    }

    public List<Holiday> between(LocalDate from, LocalDate to) {
        if (from == null || to == null || to.isBefore(from)) throw new InvalidRequestException("Rango de fechas inválido.");
        if (ChronoUnit.DAYS.between(from, to) > MAX_DAYS) throw new InvalidRequestException("El rango no puede superar los " + MAX_DAYS + " días.");
        List<Holiday> out = new ArrayList<>();
        for (int y = from.getYear(); y <= to.getYear(); y++) {
            for (Holiday h : year(y)) if (!h.date().isBefore(from) && !h.date().isAfter(to)) out.add(h);
        }
        out.sort(Comparator.comparing(Holiday::date));
        return out;
    }

    private List<Holiday> year(int year) {
        refreshIfStale(year);
        List<Holiday> stored = db.query("select day, name from holidays where country = ? and day between ? and ? order by day",
                (rs, i) -> new Holiday(rs.getDate(1).toLocalDate(), rs.getString(2)),
                COUNTRY, Date.valueOf(LocalDate.of(year, 1, 1)), Date.valueOf(LocalDate.of(year, 12, 31)));
        return stored.isEmpty() ? fallback(year) : stored;
    }

    private synchronized void refreshIfStale(int year) {
        if (!fetch) return;
        Instant now = Instant.now();
        int current = LocalDate.now().getYear();
        if (year < current - 5 || year > current + 1) return; // años lejanos: lo guardado o el respaldo
        List<Instant> fetched = db.query("select fetched_at from holiday_years where country = ? and year = ?",
                (rs, i) -> rs.getTimestamp(1).toInstant(), COUNTRY, year);
        if (!fetched.isEmpty() && fetched.getFirst().isAfter(now.minus(REFRESH))) return;
        Instant last = lastAttempt.get(year);
        if (last != null && last.isAfter(now.minus(RETRY_AFTER))) return;
        lastAttempt.put(year, now);
        try {
            String body = http.get().uri(url, year).retrieve().body(String.class);
            Map<LocalDate, String[]> days = parse(body, year);
            if (days.isEmpty()) {
                log.info("El servicio de feriados no tiene datos de {}; se usa lo guardado o el respaldo.", year);
                return;
            }
            tx.executeWithoutResult(s -> {
                db.update("delete from holidays where country = ? and day between ? and ?",
                        COUNTRY, Date.valueOf(LocalDate.of(year, 1, 1)), Date.valueOf(LocalDate.of(year, 12, 31)));
                days.forEach((d, v) -> db.update("insert into holidays (country, day, name, kind) values (?, ?, ?, ?)",
                        COUNTRY, Date.valueOf(d), v[0], v[1]));
                db.update("""
                        insert into holiday_years (country, year, fetched_at) values (?, ?, now())
                        on conflict (country, year) do update set fetched_at = excluded.fetched_at""", COUNTRY, year);
            });
            lastAttempt.remove(year);
        } catch (Exception e) {
            log.warn("No se pudieron bajar los feriados de {}: {}", year, e.getMessage());
        }
    }

    /** Fecha → {nombre, tipo}; varios feriados el mismo día se unen con « / ». Ignora entradas raras o de otro año. */
    private Map<LocalDate, String[]> parse(String body, int year) {
        Map<LocalDate, String[]> out = new TreeMap<>();
        JsonNode root = json.readTree(body == null ? "[]" : body);
        if (!root.isArray()) return out;
        for (JsonNode n : root) {
            LocalDate d;
            try {
                d = LocalDate.parse(n.path("fecha").asString(""));
            } catch (DateTimeParseException e) {
                continue;
            }
            String name = n.path("nombre").asString("").strip();
            if (d.getYear() != year || name.isEmpty()) continue;
            String kind = n.path("tipo").asString("").strip();
            out.merge(d, new String[]{name, kind.isEmpty() ? null : kind},
                    (a, b) -> a[0].contains(b[0]) ? a : new String[]{a[0] + " / " + b[0], a[1]});
        }
        out.replaceAll((d, v) -> new String[]{v[0].length() > 300 ? v[0].substring(0, 300) : v[0],
                v[1] != null && v[1].length() > 30 ? v[1].substring(0, 30) : v[1]});
        return out;
    }

    /** Respaldo sin conexión: feriados de fecha fija y los que dependen de la Pascua. Sin trasladables ni puentes. */
    static List<Holiday> fallback(int year) {
        LocalDate easter = easter(year);
        List<Holiday> out = new ArrayList<>(List.of(
                new Holiday(LocalDate.of(year, 1, 1), "Año nuevo"),
                new Holiday(easter.minusDays(48), "Carnaval"),
                new Holiday(easter.minusDays(47), "Carnaval"),
                new Holiday(LocalDate.of(year, 3, 24), "Día Nacional de la Memoria por la Verdad y la Justicia"),
                new Holiday(LocalDate.of(year, 4, 2), "Día del Veterano y de los Caídos en la Guerra de Malvinas"),
                new Holiday(easter.minusDays(2), "Viernes Santo"),
                new Holiday(LocalDate.of(year, 5, 1), "Día del Trabajador"),
                new Holiday(LocalDate.of(year, 5, 25), "Día de la Revolución de Mayo"),
                new Holiday(LocalDate.of(year, 6, 20), "Paso a la Inmortalidad del General Manuel Belgrano"),
                new Holiday(LocalDate.of(year, 7, 9), "Día de la Independencia"),
                new Holiday(LocalDate.of(year, 12, 8), "Inmaculada Concepción de María"),
                new Holiday(LocalDate.of(year, 12, 25), "Navidad")));
        out.sort(Comparator.comparing(Holiday::date));
        return out;
    }

    /** Domingo de Pascua (calendario gregoriano, algoritmo de Meeus/Jones/Butcher). */
    static LocalDate easter(int y) {
        int a = y % 19, b = y / 100, c = y % 100, d = b / 4, e = b % 4, f = (b + 8) / 25, g = (b - f + 1) / 3;
        int h = (19 * a + b - d - g + 15) % 30, i = c / 4, k = c % 4, l = (32 + 2 * e + 2 * i - h - k) % 7;
        int m = (a + 11 * h + 22 * l) / 451;
        int month = (h + l - 7 * m + 114) / 31, day = (h + l - 7 * m + 114) % 31 + 1;
        return LocalDate.of(y, month, day);
    }
}
