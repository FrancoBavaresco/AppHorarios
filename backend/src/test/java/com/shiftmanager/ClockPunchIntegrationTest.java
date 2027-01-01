package com.shiftmanager;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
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

/** Fichajes: marcación de entrada/salida, importación de CSV y comparación con lo planificado. */
@SpringBootTest(properties = "app.clock.enabled=true")
@AutoConfigureMockMvc
@Import({TestcontainersConfig.class, ClockPunchIntegrationTest.ClockConfig.class})
class ClockPunchIntegrationTest {
    static final ZoneId ZONE = ZoneId.of("America/Argentina/Buenos_Aires");

    /** Reloj que el test mueve a voluntad. */
    static class MutableClock extends Clock {
        Instant now = Instant.now();
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class ClockConfig {
        @Bean MutableClock testClock() { return new MutableClock(); }
    }

    @Autowired MockMvc mvc;
    @Autowired JsonMapper json;
    @Autowired MutableClock clock;

    String mgr, ana, beto, anaEmail, betoEmail;
    long anaId, betoId, schedule, anaDay3, anaDay4, betoDay3;
    YearMonth prev = YearMonth.now(ZONE).minusMonths(1);

    private static String email(String p) {
        return p + "-" + UUID.randomUUID().toString().substring(0, 8) + "@test.com";
    }

    private String d(int day) {
        return prev.atDay(day).toString();
    }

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

    private long typeId(String name) throws Exception {
        for (JsonNode t : body(call(get("/api/shift-types"), mgr, null))) {
            if (t.get("name").asString().equals(name)) return t.get("id").asLong();
        }
        throw new IllegalStateException(name);
    }

    private String[] hire(String first) throws Exception {
        String mail = email(first.toLowerCase());
        JsonNode c = body(call(post("/api/employees"), mgr, """
            {"firstName":"%s","lastName":"Test","email":"%s","work":{"weeklyHours":40}}""".formatted(first, mail)));
        String url = c.get("invitation").get("inviteUrl").asString();
        String token = body(call(post("/api/invitations/" + url.substring(url.lastIndexOf('/') + 1) + "/accept"), null,
                "{\"password\":\"empleado123\"}")).get("accessToken").asString();
        return new String[]{token, c.get("employee").get("id").asString(), mail};
    }

    private long shift(long member, String date, long type) throws Exception {
        return body(call(post("/api/schedules/" + schedule + "/shifts"), mgr,
                "{\"membershipId\":%d,\"workDate\":\"%s\",\"shiftTypeId\":%d}".formatted(member, date, type))
                .andExpect(status().isCreated())).get("id").asLong();
    }

    private JsonNode row(JsonNode sheet, long shiftId) {
        for (JsonNode r : sheet.get("rows")) if (r.get("shiftId").asLong() == shiftId) return r;
        throw new IllegalStateException("sin fila " + shiftId);
    }

    private JsonNode sheet() throws Exception {
        return body(call(get("/api/work-records?from=" + d(1) + "&to=" + d(28)), mgr, null).andExpect(status().isOk()));
    }

    private ResultActions importCsv(String token, String csv) throws Exception {
        return call(post("/api/work-records/import"), token, json.writeValueAsString(java.util.Map.of("content", csv)));
    }

    @BeforeEach
    void setUp() throws Exception {
        clock.now = Instant.now();
        mgr = body(call(post("/api/auth/register"), null, """
            {"companyName":"Fichajes","timeZone":"America/Argentina/Buenos_Aires","firstName":"Eva","lastName":"Encargada",
             "email":"%s","password":"secreta123"}""".formatted(email("mgr")))).get("accessToken").asString();
        String[] a = hire("Ana"), b = hire("Beto");
        ana = a[0]; anaId = Long.parseLong(a[1]); anaEmail = a[2];
        beto = b[0]; betoId = Long.parseLong(b[1]); betoEmail = b[2];
        long morning = typeId("Mañana"), afternoon = typeId("Tarde");
        schedule = body(call(post("/api/schedules"), mgr, "{\"year\":%d,\"month\":%d}".formatted(prev.getYear(), prev.getMonthValue())))
                .get("schedule").get("id").asLong();
        anaDay3 = shift(anaId, d(3), morning);    // 06-14
        anaDay4 = shift(anaId, d(4), morning);
        betoDay3 = shift(betoId, d(3), afternoon); // 14-22
        call(post("/api/schedules/" + schedule + "/publish"), mgr, "{}").andExpect(status().isOk());
    }

    @Test
    void clockInAndOutLinksTheCurrentShiftAndComparesWithThePlan() throws Exception {
        at(3, "08:12");
        call(get("/api/clock"), ana, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.open").doesNotExist())
                .andExpect(jsonPath("$.shift.shiftId").value(anaDay3))
                .andExpect(jsonPath("$.shift.startTime").value("06:00:00"));
        call(post("/api/clock/out"), ana, null).andExpect(status().isConflict());   // sin entrada

        call(post("/api/clock/in"), ana, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.shiftId").value(anaDay3))
                .andExpect(jsonPath("$.source").value("CLOCK"))
                .andExpect(jsonPath("$.open").value(true))
                .andExpect(jsonPath("$.startTime").value("08:12:00"))
                .andExpect(jsonPath("$.hours").value(0.0));
        call(post("/api/clock/in"), ana, null).andExpect(status().isConflict());    // ya está adentro
        call(post("/api/clock/out"), ana, null).andExpect(status().isBadRequest()); // mismo minuto
        call(get("/api/clock"), ana, null).andExpect(jsonPath("$.open.shiftId").value(anaDay3));

        JsonNode r = row(sheet(), anaDay3);
        assertThat(r.get("attendance").get("status").asString()).isEqualTo("OPEN");
        assertThat(sheet().get("totals").get("open").asInt()).isEqualTo(1);
        // Confirmar en bloque no pisa un fichaje en curso
        call(post("/api/work-records/confirm"), mgr, "{\"shiftIds\":[%d]}".formatted(anaDay3)).andExpect(jsonPath("$.skipped").value(1));

        at(3, "13:30");
        call(post("/api/clock/out"), ana, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.open").value(false))
                .andExpect(jsonPath("$.endTime").value("13:30:00"))
                .andExpect(jsonPath("$.hours").value(5.3));

        JsonNode s = sheet();
        r = row(s, anaDay3);
        assertThat(r.get("attendance").get("status").asString()).isEqualTo("IRREGULAR");
        assertThat(r.get("attendance").get("lateMinutes").asInt()).isEqualTo(132);
        assertThat(r.get("attendance").get("earlyLeaveMinutes").asInt()).isEqualTo(30);
        assertThat(s.get("totals").get("late").asInt()).isEqualTo(1);
        assertThat(s.get("totals").get("earlyLeave").asInt()).isEqualTo(1);
        assertThat(s.get("totals").get("open").asInt()).isZero();
        assertThat(row(s, betoDay3).get("attendance").get("status").asString()).isEqualTo("NO_RECORD");

        // Fuera de la ventana de un turno (el del día 4 empieza a las 06:00): queda como horas sin turno
        at(4, "03:00");
        call(get("/api/clock"), ana, null).andExpect(jsonPath("$.shift").doesNotExist());
        call(post("/api/clock/in"), ana, null).andExpect(status().isOk()).andExpect(jsonPath("$.shiftId").doesNotExist())
                .andExpect(jsonPath("$.branchName").value("Sucursal principal"));
        at(4, "03:45");
        call(post("/api/clock/out"), ana, null).andExpect(status().isOk()).andExpect(jsonPath("$.hours").value(0.8));

        // Dentro de la ventana, el turno del día 4 sigue libre
        at(4, "05:58");
        call(post("/api/clock/in"), ana, null).andExpect(status().isOk()).andExpect(jsonPath("$.shiftId").value(anaDay4));
        at(4, "14:00");
        call(post("/api/clock/out"), ana, null).andExpect(status().isOk());
        assertThat(row(sheet(), anaDay4).get("attendance").get("status").asString()).isEqualTo("ON_TIME");

        // Cada persona ve solo sus fichajes
        body(call(get("/api/work-records/mine?from=" + d(1) + "&to=" + d(28)), ana, null).andExpect(status().isOk()))
                .get("rows").forEach(x -> assertThat(x.get("membershipId").asLong()).isEqualTo(anaId));
    }

    @Test
    void forgottenClockOutIsFixedByTheManager() throws Exception {
        at(5, "09:00");
        long id = body(call(post("/api/clock/in"), beto, null).andExpect(status().isOk())).get("id").asLong();
        at(6, "10:00"); // 25 h después
        call(post("/api/clock/out"), beto, null).andExpect(status().isConflict());
        call(post("/api/clock/in"), beto, null).andExpect(status().isConflict());

        call(put("/api/work-records/" + id), mgr, "{\"startTime\":\"09:00\",\"endTime\":\"17:00\",\"notes\":\"Olvidó fichar la salida\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.open").value(false)).andExpect(jsonPath("$.hours").value(8.0));
        call(post("/api/clock/in"), beto, null).andExpect(status().isOk());
    }

    @Test
    void importsClockFileLinkingShiftsAndReportingBadRows() throws Exception {
        String future = LocalDate.now(ZONE).plusDays(3).toString();
        String csv = """
                ﻿Email;Fecha;Entrada;Salida;Nota
                %s;%s;06:03;14:00;
                %s;03/%02d/%d;14:20:00;21:00;"Salió antes; avisó"
                nadie@test.com;%s;06:00;14:00;
                %s;%s;06:00;14:00;
                %s;%s;25:00;14:00;
                %s;%s;10:00;12:00;
                %s;%s;08:00;12:00;
                """.formatted(anaEmail, d(4), betoEmail, prev.getMonthValue(), prev.getYear(), d(4), anaEmail, future,
                anaEmail, d(6), anaEmail, d(4), anaEmail, d(7));
        importCsv(ana, csv).andExpect(status().isForbidden());

        JsonNode res = body(importCsv(mgr, csv).andExpect(status().isOk()));
        assertThat(res.get("created").asInt()).isEqualTo(3);
        assertThat(res.get("linked").asInt()).isEqualTo(2);
        assertThat(res.get("errors")).hasSize(4);
        assertThat(res.get("errors").get(0).get("line").asInt()).isEqualTo(4);
        assertThat(res.get("errors").toString()).contains("nadie@test.com", "futura", "Hora inválida", "ya tiene horas registradas");

        JsonNode s = sheet();
        assertThat(row(s, anaDay4).get("record").get("source").asString()).isEqualTo("IMPORT");
        assertThat(row(s, anaDay4).get("attendance").get("status").asString()).isEqualTo("ON_TIME");
        JsonNode b = row(s, betoDay3);
        assertThat(b.get("attendance").get("lateMinutes").asInt()).isEqualTo(20);
        assertThat(b.get("attendance").get("earlyLeaveMinutes").asInt()).isEqualTo(60);
        assertThat(b.get("record").get("notes").asString()).isEqualTo("Salió antes; avisó");
        assertThat(s.get("extra")).hasSize(1); // día 7, sin turno

        // Reimportar el mismo archivo no duplica
        assertThat(body(importCsv(mgr, csv)).get("created").asInt()).isZero();
        importCsv(mgr, "nombre,dia\nAna,2024-01-01").andExpect(status().isBadRequest());
    }
}
