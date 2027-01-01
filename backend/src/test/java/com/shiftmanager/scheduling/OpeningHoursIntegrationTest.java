package com.shiftmanager.scheduling;

import com.shiftmanager.TestcontainersConfig;
import com.shiftmanager.branch.OpeningPlan;
import com.shiftmanager.branch.OpeningPlan.Hours;
import com.shiftmanager.branch.OpeningPlan.Season;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Horario de apertura: temporadas, predefinidos, copia entre sucursales, turnos rechazados y alertas. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
class OpeningHoursIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired JsonMapper json;
    @Autowired org.springframework.jdbc.core.JdbcTemplate jdbc;

    private static String week(String open, String close) {
        return "[" + String.join(",", Collections.nCopies(7, "{\"open\":\"%s\",\"close\":\"%s\"}".formatted(open, close))) + "]";
    }

    /** 9 a 21 todo el año, 9 a 01 en verano. */
    private static final String PLAN = "{\"week\":" + week("09:00", "21:00") + ",\"seasons\":[{\"name\":\"Verano\",\"from\":\"12-21\",\"to\":\"03-20\",\"week\":"
            + week("09:00", "01:00") + "}]}";

    private ResultActions call(MockHttpServletRequestBuilder req, String token, String content) throws Exception {
        if (token != null) req.header("Authorization", "Bearer " + token);
        if (content != null) req.contentType(MediaType.APPLICATION_JSON).content(content);
        return mvc.perform(req);
    }

    private JsonNode body(ResultActions r) throws Exception {
        return json.readTree(r.andReturn().getResponse().getContentAsString());
    }

    private static String email(String p) { return p + "-" + UUID.randomUUID().toString().substring(0, 8) + "@test.com"; }

    private String register() throws Exception {
        return body(call(post("/api/auth/register"), null, """
            {"companyName":"Locales","timeZone":"America/Argentina/Buenos_Aires","firstName":"Eva","lastName":"Dueña",
             "email":"%s","password":"secreta123"}""".formatted(email("eva")))).get("accessToken").asString();
    }

    private long schedule(String token, long branch, int year, int month) throws Exception {
        return body(call(post("/api/schedules"), token, "{\"branchId\":%d,\"year\":%d,\"month\":%d}".formatted(branch, year, month))
                .andExpect(status().isCreated())).get("schedule").get("id").asLong();
    }

    private ResultActions shift(String token, long schedule, String date, String start, String end) throws Exception {
        return call(post("/api/schedules/" + schedule + "/shifts"), token,
                "{\"membershipId\":null,\"workDate\":\"%s\",\"startTime\":\"%s\",\"endTime\":\"%s\"}".formatted(date, start, end));
    }

    private String apply(String plan, Long... branches) {
        return "{\"branchIds\":" + List.of(branches) + ",\"plan\":" + plan + "}";
    }

    @Test
    void shiftsStayInsideTheOpeningHoursOfTheSeason() throws Exception {
        String mgr = register();
        long main = body(call(get("/api/branches"), mgr, null)).get(0).get("id").asLong();
        long norte = body(call(post("/api/branches"), mgr, "{\"name\":\"Norte\"}")).get("id").asLong();
        int y = LocalDate.now().getYear() + 1;
        long jan = schedule(mgr, main, y, 1), jun = schedule(mgr, main, y, 6);

        // Sin horario definido no hay límite
        long early = body(shift(mgr, jun, y + "-06-02", "06:00", "14:00").andExpect(status().isCreated())).get("id").asLong();

        // Un pedido copia el mismo horario a las dos sucursales
        call(put("/api/branches/opening-hours"), mgr, apply(PLAN, main, norte)).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2)).andExpect(jsonPath("$[1].openingHours.seasons[0].name").value("Verano"));
        call(get("/api/branches/" + norte), mgr, null).andExpect(jsonPath("$.openingHours.week[6].close").value("21:00"));
        call(get("/api/schedules/" + jun), mgr, null).andExpect(jsonPath("$.openingHours.week[0].open").value("09:00"));
        call(get("/api/branches/" + norte + "/history"), mgr, null).andExpect(jsonPath("$[0].action").value("BRANCH_HOURS_UPDATED"));

        // Verano: hasta la 01:00 (también un turno que empieza después de medianoche); el resto del año, hasta las 21
        shift(mgr, jan, y + "-01-10", "17:00", "01:00").andExpect(status().isCreated());
        shift(mgr, jan, y + "-01-11", "00:00", "01:00").andExpect(status().isCreated());
        shift(mgr, jan, y + "-01-10", "17:00", "02:00").andExpect(status().isConflict());
        shift(mgr, jun, y + "-06-10", "13:00", "21:00").andExpect(status().isCreated());
        shift(mgr, jun, y + "-06-10", "17:00", "01:00").andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Queda fuera del horario del local: el 10/06 Sucursal principal abre de 09:00 a 21:00."));

        // El que ya estaba se avisa, se le puede cambiar la observación sin mover las horas, pero no correrlo a otra hora de afuera
        JsonNode issues = body(call(get("/api/schedules/" + jun + "/issues"), mgr, null));
        assertThat(issues.findValuesAsString("code").stream().filter("OUT_OF_HOURS"::equals)).hasSize(1);
        String edit = "{\"membershipId\":null,\"workDate\":\"" + y + "-06-02\",\"startTime\":\"%s\",\"endTime\":\"14:00\",\"notes\":\"x\"}";
        call(put("/api/schedules/" + jun + "/shifts/" + early), mgr, edit.formatted("06:00")).andExpect(status().isOk());
        call(put("/api/schedules/" + jun + "/shifts/" + early), mgr, edit.formatted("07:00")).andExpect(status().isConflict());

        // Quitar el horario
        call(put("/api/branches/opening-hours"), mgr, apply("null", main)).andExpect(jsonPath("$[0].openingHours").isEmpty());
        shift(mgr, jun, y + "-06-10", "17:00", "01:00").andExpect(status().isCreated());
    }

    /** Cambiar el cierre de la 01:00 a las 22:00 vale desde hoy: lo ya trabajado hasta la 01:00 queda como estaba. */
    @Test
    void pastDaysKeepTheHoursTheyWereWorkedWith() throws Exception {
        String mgr = register();
        long main = body(call(get("/api/branches"), mgr, null)).get(0).get("id").asLong();
        LocalDate today = LocalDate.now(java.time.ZoneId.of("America/Argentina/Buenos_Aires")), past = today.minusDays(1);
        long now = schedule(mgr, main, today.getYear(), today.getMonthValue());
        long before = past.getMonth() == today.getMonth() ? now : schedule(mgr, main, past.getYear(), past.getMonthValue());
        long worked = body(shift(mgr, before, past.toString(), "17:00", "01:00").andExpect(status().isCreated())).get("id").asLong();

        // Como si el horario hasta la 01:00 viniera de antes
        String until1 = "{\"week\":" + week("09:00", "01:00") + ",\"seasons\":[]}", until22 = until1.replace("01:00", "22:00");
        jdbc.update("update branches set opening_hours = ?::jsonb where id = ?", until1, main);

        // Dos cambios el mismo día: para ayer sigue contando el original
        call(put("/api/branches/opening-hours"), mgr, apply(until1.replace("01:00", "23:00"), main)).andExpect(status().isOk());
        call(put("/api/branches/opening-hours"), mgr, apply(until22, main)).andExpect(status().isOk());

        call(get("/api/schedules/" + before), mgr, null)
                .andExpect(jsonPath("$.shifts[?(@.id==" + worked + ")].endTime").value("01:00:00"))
                .andExpect(jsonPath("$.shifts[?(@.id==" + worked + ")].hours").value(8.0))
                .andExpect(jsonPath("$.openingHours.week[0].close").value("22:00"))
                .andExpect(jsonPath("$.openingHistory.length()").value(1))
                .andExpect(jsonPath("$.openingHistory[0].until").value(past.toString()))
                .andExpect(jsonPath("$.openingHistory[0].plan.week[0].close").value("01:00"));
        assertThat(body(call(get("/api/schedules/" + before + "/issues"), mgr, null)).findValuesAsString("code")).doesNotContain("OUT_OF_HOURS");

        // Ayer se corrige y se completa con el horario de ayer; desde hoy, con el nuevo
        call(put("/api/schedules/" + before + "/shifts/" + worked), mgr,
                "{\"membershipId\":null,\"workDate\":\"" + past + "\",\"startTime\":\"18:00\",\"endTime\":\"01:00\"}").andExpect(status().isOk());
        shift(mgr, before, past.toString(), "17:00", "02:00").andExpect(status().isConflict());
        shift(mgr, now, today.toString(), "17:00", "01:00").andExpect(status().isConflict());
        shift(mgr, now, today.toString(), "14:00", "22:00").andExpect(status().isCreated());
    }

    /** «24 y 31 de diciembre de 9 a 18»: se crea una vez y rige en las sucursales elegidas, encima del horario de cada una. */
    @Test
    void companySeasonsAndHolidays() throws Exception {
        String mgr = register(), other = register();
        long main = body(call(get("/api/branches"), mgr, null)).get(0).get("id").asLong();
        long norte = body(call(post("/api/branches"), mgr, "{\"name\":\"Norte\"}")).get("id").asLong();
        call(put("/api/branches/opening-hours"), mgr, apply(PLAN, main, norte)).andExpect(status().isOk());
        int y = LocalDate.now().getYear() + 1;
        long a = schedule(mgr, main, y, 12), b = schedule(mgr, norte, y, 12);

        String body = "{\"name\":\"Fiestas\",\"kind\":\"HOLIDAY\",\"dates\":[{\"from\":\"12-24\",\"to\":\"12-24\"},{\"from\":\"12-31\",\"to\":\"12-31\"}],\"week\":%s,\"branchIds\":%s}";
        long id = body(call(post("/api/special-hours"), mgr, body.formatted(week("09:00", "18:00"), "null")).andExpect(status().isCreated())).get("id").asLong();

        for (long s : List.of(a, b)) {
            shift(mgr, s, y + "-12-24", "10:00", "18:00").andExpect(status().isCreated());
            shift(mgr, s, y + "-12-31", "13:00", "21:00").andExpect(status().isConflict());
            shift(mgr, s, y + "-12-25", "17:00", "01:00").andExpect(status().isCreated()); // sigue el verano
        }
        // El horario propio no se toca: el festivo va aparte
        call(get("/api/branches/" + main), mgr, null).andExpect(jsonPath("$.openingHours.seasons.length()").value(1))
                .andExpect(jsonPath("$.specialSeasons.length()").value(2));
        call(get("/api/schedules/" + a), mgr, null).andExpect(jsonPath("$.specialSeasons[1].from").value("12-31"));
        // Una sucursal nueva también lo toma
        call(post("/api/branches"), mgr, "{\"name\":\"Sur\"}").andExpect(jsonPath("$.specialSeasons.length()").value(2));

        // Solo en una sucursal; al borrarlo vuelve el horario de siempre
        call(put("/api/special-hours/" + id), mgr, body.formatted(week("09:00", "18:00"), "[" + norte + "]")).andExpect(status().isOk());
        shift(mgr, a, y + "-12-31", "13:00", "21:00").andExpect(status().isCreated());
        shift(mgr, b, y + "-12-31", "13:00", "21:00").andExpect(status().isConflict());
        // Cerrado ese día
        call(put("/api/special-hours/" + id), mgr, body.formatted("[null,null,null,null,null,null,null]", "null")).andExpect(status().isOk());
        shift(mgr, b, y + "-12-31", "10:00", "12:00").andExpect(status().isConflict());

        call(post("/api/special-hours"), mgr, body.formatted(week("09:00", "18:00"), "null")).andExpect(status().isConflict()); // mismo nombre
        call(post("/api/special-hours"), other, body.formatted(week("09:00", "18:00"), "[" + main + "]")).andExpect(status().isNotFound());
        call(put("/api/special-hours/" + id), other, body.formatted(week("09:00", "18:00"), "null")).andExpect(status().isNotFound());
        call(delete("/api/special-hours/" + id), other, null).andExpect(status().isNotFound());
        call(post("/api/special-hours"), other, body.formatted(week("09:00", "18:00"), "null").replace("HOLIDAY", "SEASON")).andExpect(status().isBadRequest());
        call(get("/api/special-hours"), other, null).andExpect(jsonPath("$.length()").value(0));

        call(delete("/api/special-hours/" + id), mgr, null).andExpect(status().isNoContent());
        shift(mgr, b, y + "-12-31", "13:00", "21:00").andExpect(status().isCreated());
    }

    /** Un día cerrado vale también donde nadie definió el horario habitual; los demás días siguen sin límite. */
    @Test
    void closedDaysApplyWithoutRegularHours() throws Exception {
        String mgr = register();
        long main = body(call(get("/api/branches"), mgr, null)).get(0).get("id").asLong();
        int y = LocalDate.now().getYear() + 1;
        long s = schedule(mgr, main, y, 8);
        call(post("/api/special-hours"), mgr, ("{\"name\":\"Inventario\",\"kind\":\"CLOSED\",\"dates\":[{\"from\":\"08-10\",\"to\":\"08-10\"}],"
                + "\"week\":[null,null,null,null,null,null,null],\"year\":%d}").formatted(y)).andExpect(status().isCreated());
        call(post("/api/special-hours"), mgr, "{\"name\":\"Feriado\",\"kind\":\"HOLIDAY\",\"dates\":[{\"from\":\"08-12\",\"to\":\"08-12\"}],\"week\":" + week("09:00", "18:00") + "}")
                .andExpect(status().isCreated());
        shift(mgr, s, y + "-08-10", "10:00", "14:00").andExpect(status().isConflict()).andExpect(jsonPath("$.detail")
                .value("Queda fuera del horario del local: el 10/08 Sucursal principal está cerrada (Inventario)."));
        shift(mgr, s, y + "-08-09", "22:00", "06:00").andExpect(status().isConflict()).andExpect(jsonPath("$.detail")
                .value("Queda fuera del horario del local: el 09/08 Sucursal principal está cerrada al día siguiente."));
        shift(mgr, s, y + "-08-11", "22:00", "06:00").andExpect(status().isCreated());
        shift(mgr, s, y + "-08-12", "06:00", "23:00").andExpect(status().isCreated()); // el festivo necesita el horario habitual
        call(get("/api/branches/" + main), mgr, null).andExpect(jsonPath("$.openingHours").value(org.hamcrest.Matchers.nullValue()));
    }

    /** Días cerrados: varios seguidos, de un solo año, y mandan aunque haya un festivo en el medio. */
    @Test
    void closedDays() throws Exception {
        String mgr = register();
        long main = body(call(get("/api/branches"), mgr, null)).get(0).get("id").asLong();
        call(put("/api/branches/opening-hours"), mgr, apply(PLAN, main)).andExpect(status().isOk());
        int y = LocalDate.now().getYear() + 1;
        long s = schedule(mgr, main, y, 8), later = schedule(mgr, main, y + 1, 8);
        shift(mgr, s, y + "-08-11", "09:00", "17:00").andExpect(status().isCreated());

        String none = "[null,null,null,null,null,null,null]";
        String closed = "{\"name\":\"Refacción\",\"kind\":\"CLOSED\",\"dates\":[{\"from\":\"08-10\",\"to\":\"08-15\"}],\"week\":%s,\"branchIds\":null,\"year\":" + y + "}";
        call(post("/api/special-hours"), mgr, closed.formatted(none)).andExpect(status().isCreated()).andExpect(jsonPath("$.year").value(y));
        call(post("/api/special-hours"), mgr, "{\"name\":\"Feriado\",\"kind\":\"HOLIDAY\",\"dates\":[{\"from\":\"08-12\",\"to\":\"08-12\"}],\"week\":" + week("09:00", "18:00") + "}")
                .andExpect(status().isCreated());
        call(post("/api/special-hours"), mgr, closed.formatted(week("09:00", "18:00")).replace("Refacción", "Otro")).andExpect(status().isBadRequest());

        shift(mgr, s, y + "-08-10", "10:00", "14:00").andExpect(status().isConflict()).andExpect(jsonPath("$.detail")
                .value("Queda fuera del horario del local: el 10/08 Sucursal principal está cerrada (Refacción)."));
        shift(mgr, s, y + "-08-12", "10:00", "14:00").andExpect(status().isConflict()); // el festivo no abre un local cerrado
        shift(mgr, s, y + "-08-16", "10:00", "14:00").andExpect(status().isCreated());
        shift(mgr, later, (y + 1) + "-08-10", "10:00", "14:00").andExpect(status().isCreated()); // era solo ese año

        // El turno que ya estaba se avisa; los días cerrados no piden personal
        JsonNode issues = body(call(get("/api/schedules/" + s + "/issues"), mgr, null));
        List<String> out = new java.util.ArrayList<>(), empty = new java.util.ArrayList<>();
        issues.forEach(i -> {
            if (i.get("code").asString().equals("OUT_OF_HOURS")) out.add(i.get("date").asString());
            if (i.get("code").asString().equals("NO_COVERAGE")) empty.add(i.get("date").asString());
        });
        assertThat(out).containsExactly(y + "-08-11");
        assertThat(empty).doesNotContain(y + "-08-10", y + "-08-12", y + "-08-15").contains(y + "-08-17");
    }

    @Test
    void templatesAndPermissions() throws Exception {
        String mgr = register(), other = register();
        long main = body(call(get("/api/branches"), mgr, null)).get(0).get("id").asLong();
        long foreign = body(call(get("/api/branches"), other, null)).get(0).get("id").asLong();

        String t = "{\"name\":\"%s\",\"plan\":%s}";
        long id = body(call(post("/api/opening-templates"), mgr, t.formatted("Común", PLAN)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.summary").value("todos los días de 09:00 a 21:00 · Verano (21/12 al 20/03): todos los días de 09:00 a 01:00")))
                .get("id").asLong();
        call(post("/api/opening-templates"), mgr, t.formatted("común", PLAN)).andExpect(status().isConflict());
        call(put("/api/opening-templates/" + id), mgr, t.formatted("Largo", PLAN)).andExpect(jsonPath("$.name").value("Largo"));

        // Editarlo actualiza en el mismo guardado las sucursales que se piden; con una ajena no cambia nada
        String until22 = PLAN.replace("01:00", "22:00");
        String withBranches = "{\"name\":\"Largo\",\"plan\":%s,\"branchIds\":%s}";
        call(put("/api/opening-templates/" + id), mgr, withBranches.formatted(until22, List.of(main, foreign))).andExpect(status().isNotFound());
        call(get("/api/opening-templates"), mgr, null).andExpect(jsonPath("$[0].plan.seasons[0].week[0].close").value("01:00"));
        call(put("/api/opening-templates/" + id), mgr, withBranches.formatted(until22, List.of(main))).andExpect(status().isOk());
        call(get("/api/branches/" + main), mgr, null).andExpect(jsonPath("$.openingHours.seasons[0].week[0].close").value("22:00"));
        call(put("/api/branches/opening-hours"), mgr, apply("null", main)).andExpect(status().isOk());

        // Otra empresa no lo ve ni lo toca, y nadie cambia sucursales ajenas
        call(get("/api/opening-templates"), other, null).andExpect(jsonPath("$.length()").value(0));
        call(put("/api/opening-templates/" + id), other, t.formatted("X", PLAN)).andExpect(status().isNotFound());
        call(delete("/api/opening-templates/" + id), other, null).andExpect(status().isNotFound());
        call(put("/api/branches/opening-hours"), mgr, apply(PLAN, main, foreign)).andExpect(status().isNotFound());
        call(get("/api/branches/" + main), mgr, null).andExpect(jsonPath("$.openingHours").isEmpty());

        // Datos inválidos
        for (String bad : List.of(PLAN.replaceFirst("09:00", "25:00"), PLAN.replace("03-20", "02-31"),
                "{\"week\":[null,null,null,null,null,null,null],\"seasons\":[]}", "{\"week\":[],\"seasons\":[]}")) {
            call(put("/api/branches/opening-hours"), mgr, apply(bad, main)).andExpect(status().isBadRequest());
        }

        // Un empleado la ve pero no la cambia
        String url = body(call(post("/api/employees"), mgr, """
            {"firstName":"Ana","lastName":"Test","email":"%s","branchId":%d,"work":{}}""".formatted(email("ana"), main))
                .andExpect(status().isCreated())).get("invitation").get("inviteUrl").asString();
        String ana = body(call(post("/api/invitations/" + url.substring(url.lastIndexOf('/') + 1) + "/accept"), null,
                "{\"password\":\"empleado123\"}")).get("accessToken").asString();
        call(put("/api/branches/opening-hours"), ana, apply(PLAN, main)).andExpect(status().isForbidden());
        call(get("/api/opening-templates"), ana, null).andExpect(status().isForbidden());

        call(delete("/api/opening-templates/" + id), mgr, null).andExpect(status().isNoContent());
        call(get("/api/opening-templates"), mgr, null).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void closedDaysRoundTheClockAndShortestSeason() {
        Hours day = new Hours("09:00", "21:00"), always = new Hours("00:00", "00:00");
        LocalDate monday = LocalDate.of(2027, 1, 4), sunday = monday.minusDays(1);
        OpeningPlan closedSundays = new OpeningPlan(java.util.Arrays.asList(day, day, day, day, day, day, null),
                List.of(new Season("Verano", "12-21", "03-20", Collections.nCopies(7, new Hours("09:00", "01:00"))),
                        new Season("Navidad", "12-24", "12-24", Collections.nCopies(7, new Hours("09:00", "18:00")))));
        assertThat(closedSundays.on(LocalDate.of(2027, 6, 6))).isNull(); // domingo
        assertThat(closedSundays.describe(LocalDate.of(2027, 6, 6))).isEqualTo("está cerrada");
        assertThat(closedSundays.on(LocalDate.of(2027, 12, 24)).close()).isEqualTo("18:00");
        assertThat(closedSundays.on(LocalDate.of(2027, 3, 20)).close()).isEqualTo("01:00");
        assertThat(closedSundays.on(LocalDate.of(2027, 3, 22)).close()).isEqualTo("21:00");

        OpeningPlan nonstop = new OpeningPlan(Collections.nCopies(7, always), List.of());
        assertThat(nonstop.allows(sunday.atTime(22, 0), monday.atTime(6, 0))).isTrue();
    }
}
