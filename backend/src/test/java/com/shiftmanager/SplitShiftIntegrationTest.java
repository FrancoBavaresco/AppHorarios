package com.shiftmanager;

import org.junit.jupiter.api.BeforeEach;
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

import java.time.*;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Horario cortado: dos tramos en un turno, horas sin la pausa, fichaje por tramo y asistencia. */
@SpringBootTest(properties = "app.clock.enabled=true")
@AutoConfigureMockMvc
@Import({TestcontainersConfig.class, ClockPunchIntegrationTest.ClockConfig.class})
class SplitShiftIntegrationTest {
    static final ZoneId ZONE = ZoneId.of("America/Argentina/Buenos_Aires");

    @Autowired MockMvc mvc;
    @Autowired JsonMapper json;
    @Autowired ClockPunchIntegrationTest.MutableClock clock;

    String mgr, ana;
    long anaId, schedule, split;
    YearMonth prev = YearMonth.now(ZONE).minusMonths(1);

    private static String email(String p) {
        return p + "-" + UUID.randomUUID().toString().substring(0, 8) + "@test.com";
    }

    private String d(int day) { return prev.atDay(day).toString(); }

    private void at(int day, String time) {
        clock.now = prev.atDay(day).atTime(LocalTime.parse(time)).atZone(ZONE).toInstant();
    }

    private ResultActions call(MockHttpServletRequestBuilder req, String token, String content) throws Exception {
        if (token != null) req.header("Authorization", "Bearer " + token);
        if (content != null) req.contentType(MediaType.APPLICATION_JSON).content(content);
        return mvc.perform(req);
    }

    private JsonNode body(ResultActions r) throws Exception {
        return json.readTree(r.andReturn().getResponse().getContentAsString());
    }

    private ResultActions shift(String content) throws Exception {
        return call(post("/api/schedules/" + schedule + "/shifts"), mgr, content);
    }

    private JsonNode row(long shiftId) throws Exception {
        JsonNode sheet = body(call(get("/api/work-records?from=" + d(1) + "&to=" + d(28)), mgr, null).andExpect(status().isOk()));
        for (JsonNode r : sheet.get("rows")) if (r.get("shiftId").asLong() == shiftId) return r;
        throw new IllegalStateException("sin fila " + shiftId);
    }

    @BeforeEach
    void setUp() throws Exception {
        clock.now = Instant.now();
        mgr = body(call(post("/api/auth/register"), null, """
            {"companyName":"Cortados","timeZone":"America/Argentina/Buenos_Aires","firstName":"Eva","lastName":"Encargada",
             "email":"%s","password":"secreta123"}""".formatted(email("mgr")))).get("accessToken").asString();
        JsonNode c = body(call(post("/api/employees"), mgr, """
            {"firstName":"Ana","lastName":"Test","email":"%s","work":{"weeklyHours":40}}""".formatted(email("ana"))));
        String url = c.get("invitation").get("inviteUrl").asString();
        ana = body(call(post("/api/invitations/" + url.substring(url.lastIndexOf('/') + 1) + "/accept"), null,
                "{\"password\":\"empleado123\"}")).get("accessToken").asString();
        anaId = c.get("employee").get("id").asLong();
        schedule = body(call(post("/api/schedules"), mgr, "{\"year\":%d,\"month\":%d}".formatted(prev.getYear(), prev.getMonthValue())))
                .get("schedule").get("id").asLong();
        for (JsonNode t : body(call(get("/api/shift-types"), mgr, null))) {
            if (t.get("name").asString().equals("Cortado")) {
                split = t.get("id").asLong();
                assertThat(t.get("defaultBreakStart").asString()).isEqualTo("13:00:00");
                assertThat(t.get("defaultBreakEnd").asString()).isEqualTo("17:00:00");
            }
        }
        assertThat(split).isPositive();
    }

    @Test
    void splitShiftsUseTwoSegmentsAndCountHoursWithoutTheBreak() throws Exception {
        // Con el tipo «Cortado» y sin horas: 09–13 / 17–21 = 8 h
        long s3 = body(shift("{\"membershipId\":%d,\"workDate\":\"%s\",\"shiftTypeId\":%d}".formatted(anaId, d(3), split))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.startTime").value("09:00:00"))
                .andExpect(jsonPath("$.breakStart").value("13:00:00"))
                .andExpect(jsonPath("$.breakEnd").value("17:00:00"))
                .andExpect(jsonPath("$.endTime").value("21:00:00"))
                .andExpect(jsonPath("$.hours").value(8.0))).get("id").asLong();

        // Horas propias: 08–12 / 16:30–20:30 (los dos tramos editables)
        long s4 = body(shift("""
                {"membershipId":%d,"workDate":"%s","startTime":"08:00","breakStart":"12:00","breakEnd":"16:30","endTime":"20:30"}"""
                .formatted(anaId, d(4))).andExpect(status().isCreated())
                .andExpect(jsonPath("$.hours").value(8.0))).get("id").asLong();
        // Cambiar a corrido: sin pausa
        call(put("/api/schedules/" + schedule + "/shifts/" + s4), mgr, """
                {"membershipId":%d,"workDate":"%s","startTime":"08:00","endTime":"16:00"}""".formatted(anaId, d(4)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.breakStart").doesNotExist())
                .andExpect(jsonPath("$.hours").value(8.0));

        // Validaciones: falta un extremo de la pausa, tramos desordenados, superposición con la pausa del cortado
        shift("""
                {"membershipId":%d,"workDate":"%s","startTime":"09:00","breakStart":"13:00","endTime":"21:00"}""".formatted(anaId, d(5)))
                .andExpect(status().isBadRequest());
        shift("""
                {"membershipId":%d,"workDate":"%s","startTime":"09:00","breakStart":"13:00","breakEnd":"12:00","endTime":"21:00"}"""
                .formatted(anaId, d(5))).andExpect(status().isBadRequest());
        shift("""
                {"membershipId":%d,"workDate":"%s","startTime":"14:00","endTime":"16:00"}""".formatted(anaId, d(3)))
                .andExpect(status().isConflict());

        // Tipo cortado propio: necesita las cuatro horas en orden
        call(post("/api/shift-types"), mgr, """
                {"name":"Cortado largo","color":"#0ea5e9","defaultStart":"08:00","defaultEnd":"22:00",
                 "defaultBreakStart":"12:00","defaultBreakEnd":"18:00","dayOff":false}""").andExpect(status().isCreated())
                .andExpect(jsonPath("$.defaultBreakStart").value("12:00:00"));
        call(post("/api/shift-types"), mgr, """
                {"name":"Roto","color":"#0ea5e9","defaultStart":"08:00","defaultEnd":"22:00","defaultBreakStart":"12:00","dayOff":false}""")
                .andExpect(status().isConflict());

        call(post("/api/schedules/" + schedule + "/publish"), mgr, "{}").andExpect(status().isOk());

        // La empleada lo ve con sus dos tramos
        call(get("/api/calendar?from=" + d(3) + "&to=" + d(3)), ana, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.shifts[0].breakStart").value("13:00:00"))
                .andExpect(jsonPath("$.shifts[0].hours").value(8.0));

        // Fichaje por tramo: el segundo tramo se asocia al mismo turno
        at(3, "09:03");
        call(post("/api/clock/in"), ana, null).andExpect(jsonPath("$.shiftId").value(s3)).andExpect(jsonPath("$.segment").value(1));
        at(3, "13:00");
        call(post("/api/clock/out"), ana, null).andExpect(status().isOk());
        at(3, "16:50");
        call(get("/api/clock"), ana, null).andExpect(jsonPath("$.shift.shiftId").value(s3)).andExpect(jsonPath("$.shift.segment").value(2));
        call(post("/api/clock/in"), ana, null).andExpect(jsonPath("$.shiftId").value(s3)).andExpect(jsonPath("$.segment").value(2));
        at(3, "20:30");
        call(post("/api/clock/out"), ana, null).andExpect(status().isOk());

        JsonNode r = row(s3);
        assertThat(r.get("scheduledHours").asDouble()).isEqualTo(8.0);
        assertThat(r.get("record").get("segment").asInt()).isEqualTo(1);
        assertThat(r.get("secondRecord").get("segment").asInt()).isEqualTo(2);
        assertThat(r.get("attendance").get("lateMinutes").asInt()).isEqualTo(3);
        assertThat(r.get("attendance").get("earlyLeaveMinutes").asInt()).isEqualTo(30);
        assertThat(r.get("attendance").get("status").asString()).isEqualTo("IRREGULAR");
    }

    @Test
    void confirmingAndImportingFillBothSegments() throws Exception {
        long s3 = body(shift("{\"membershipId\":%d,\"workDate\":\"%s\",\"shiftTypeId\":%d}".formatted(anaId, d(3), split))).get("id").asLong();
        long s4 = body(shift("{\"membershipId\":%d,\"workDate\":\"%s\",\"shiftTypeId\":%d}".formatted(anaId, d(4), split))).get("id").asLong();
        call(post("/api/schedules/" + schedule + "/publish"), mgr, "{}").andExpect(status().isOk());

        // Confirmar lo programado crea un registro por tramo
        call(post("/api/work-records/confirm"), mgr, "{\"shiftIds\":[%d]}".formatted(s3)).andExpect(jsonPath("$.created").value(1));
        JsonNode r = row(s3);
        assertThat(r.get("record").get("hours").asDouble()).isEqualTo(4.0);
        assertThat(r.get("secondRecord").get("hours").asDouble()).isEqualTo(4.0);
        assertThat(r.get("attendance").get("status").asString()).isEqualTo("ON_TIME");

        // Solo el primer tramo registrado: el segundo, ya pasado, cuenta como salida anticipada
        call(post("/api/work-records"), mgr, """
                {"shiftId":%d,"startTime":"09:00","endTime":"13:00"}""".formatted(s4)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.segment").value(1));
        assertThat(row(s4).get("attendance").get("earlyLeaveMinutes").asInt()).isEqualTo(240);
        // CSV con el segundo tramo: se asocia al mismo turno
        String email = body(call(get("/api/me"), ana, null)).get("email").asString();
        call(post("/api/work-records/import"), mgr, json.writeValueAsString(java.util.Map.of("content",
                "email,fecha,entrada,salida\n" + email + "," + d(4) + ",17:00,21:00\n")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.linked").value(1));
        assertThat(row(s4).get("secondRecord").get("segment").asInt()).isEqualTo(2);
        assertThat(row(s4).get("attendance").get("status").asString()).isEqualTo("ON_TIME");
    }
}
