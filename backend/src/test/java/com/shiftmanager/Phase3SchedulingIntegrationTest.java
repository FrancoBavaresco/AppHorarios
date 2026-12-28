package com.shiftmanager;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
class Phase3SchedulingIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired JsonMapper json;
    @Autowired JdbcTemplate jdbc;

    String mgr;          // token del encargado
    String emp;          // token del empleado
    long empMember;      // membershipId del empleado
    long morning, night, dayOff; // tipos de turno por defecto

    // ------------------------------------------------------------------ helpers

    private static String email(String p) {
        return p + "-" + UUID.randomUUID().toString().substring(0, 8) + "@test.com";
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

    private long schedule(int year, int month, boolean copyPrevious) throws Exception {
        return body(call(post("/api/schedules"), mgr,
                "{\"year\":%d,\"month\":%d,\"copyPreviousMonth\":%s}".formatted(year, month, copyPrevious))
                .andExpect(status().isCreated())).get("schedule").get("id").asLong();
    }

    private ResultActions addShift(long scheduleId, String content) throws Exception {
        return call(post("/api/schedules/" + scheduleId + "/shifts"), mgr, content);
    }

    private String byType(long member, String date, long type) {
        return "{\"membershipId\":%d,\"workDate\":\"%s\",\"shiftTypeId\":%d}".formatted(member, date, type);
    }

    private String byTime(long member, String date, String start, String end) {
        return "{\"membershipId\":%d,\"workDate\":\"%s\",\"startTime\":\"%s\",\"endTime\":\"%s\"}"
                .formatted(member, date, start, end);
    }

    private List<String> codes(JsonNode issues) {
        List<String> out = new ArrayList<>();
        issues.forEach(i -> out.add(i.get("code").asString()));
        return out;
    }

    @BeforeEach
    void setUp() throws Exception {
        mgr = body(call(post("/api/auth/register"), null, """
            {"companyName":"Hotel","timeZone":"America/Argentina/Buenos_Aires","firstName":"Ana","lastName":"Encargada",
             "email":"%s","password":"secreta123"}""".formatted(email("mgr")))).get("accessToken").asString();
        JsonNode created = body(call(post("/api/employees"), mgr, """
            {"firstName":"Juan","lastName":"Pérez","email":"%s","work":{"weeklyHours":16}}""".formatted(email("emp"))));
        empMember = created.get("employee").get("id").asLong();
        String url = created.get("invitation").get("inviteUrl").asString();
        emp = body(call(post("/api/invitations/" + url.substring(url.lastIndexOf('/') + 1) + "/accept"), null,
                "{\"password\":\"empleado123\"}")).get("accessToken").asString();
        morning = typeId("Mañana");
        night = typeId("Noche");
        dayOff = typeId("Franco");
    }

    // ------------------------------------------------------------------ tests

    @Test
    void newCompanyGetsDefaultShiftTypes() throws Exception {
        call(get("/api/shift-types"), mgr, null).andExpect(jsonPath("$.length()").value(5)); // Mañana, Tarde, Noche, Cortado y Franco
        call(post("/api/shift-types"), emp, "{\"name\":\"Partido\",\"color\":\"#000000\"}").andExpect(status().isForbidden());
        call(post("/api/shift-types"), mgr, "{\"name\":\"mañana\",\"color\":\"#000000\"}").andExpect(status().isConflict());
        call(post("/api/shift-types"), mgr, "{\"name\":\"Partido\",\"color\":\"rojo\"}").andExpect(status().isBadRequest());
    }

    @Test
    void shiftsUseCompanyTimeZoneAndSupportOvernight() throws Exception {
        long s = schedule(2026, 12, false);
        addShift(s, byType(empMember, "2026-12-01", morning))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.startTime").value("06:00:00"))
                .andExpect(jsonPath("$.startsAt").value("2026-12-01T09:00:00Z")) // UTC-3
                .andExpect(jsonPath("$.hours").value(8.0))
                .andExpect(jsonPath("$.overnight").value(false));
        addShift(s, byType(empMember, "2026-12-02", night))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.overnight").value(true))
                .andExpect(jsonPath("$.endsAt").value("2026-12-03T09:00:00Z"))
                .andExpect(jsonPath("$.hours").value(8.0));
    }

    @Test
    void planningRulesRejectInvalidShifts() throws Exception {
        long s = schedule(2026, 12, false);
        addShift(s, byType(empMember, "2026-12-02", night)).andExpect(status().isCreated());
        // 22:00 del 2 a 06:00 del 3: un turno de 05:00 el día 3 se superpone
        addShift(s, byTime(empMember, "2026-12-03", "05:00", "13:00")).andExpect(status().isConflict());
        // Empieza justo cuando termina el nocturno: válido
        addShift(s, byTime(empMember, "2026-12-03", "06:00", "10:00")).andExpect(status().isCreated());
        // Franco en un día con turno
        addShift(s, byType(empMember, "2026-12-03", dayOff)).andExpect(status().isConflict());
        addShift(s, byType(empMember, "2026-12-05", dayOff)).andExpect(status().isCreated()).andExpect(jsonPath("$.dayOff").value(true));
        addShift(s, byType(empMember, "2026-12-05", morning)).andExpect(status().isConflict());
        // Fuera del mes, sin horario, inicio = fin
        addShift(s, byType(empMember, "2027-01-01", morning)).andExpect(status().isBadRequest());
        addShift(s, "{\"membershipId\":%d,\"workDate\":\"2026-12-10\"}".formatted(empMember)).andExpect(status().isBadRequest());
        addShift(s, byTime(empMember, "2026-12-10", "08:00", "08:00")).andExpect(status().isBadRequest());
    }

    @Test
    void issuesDetectShortRestAndWeeklyHours() throws Exception {
        // Un mes futuro (diciembre de 2037 empieza martes, como el de 2026): los días sin personal se avisan desde hoy
        long s = schedule(2037, 12, false);
        addShift(s, byType(empMember, "2037-12-01", night)).andExpect(status().isCreated());          // termina 06:00 del 2
        addShift(s, byTime(empMember, "2037-12-02", "14:00", "22:00")).andExpect(status().isCreated()); // 8 h de descanso
        addShift(s, byType(empMember, "2037-12-03", morning)).andExpect(status().isCreated());        // 24 h esa semana > 16

        List<String> codes = codes(body(call(get("/api/schedules/" + s + "/issues"), mgr, null).andExpect(status().isOk())));
        assertThat(codes).contains("SHORT_REST", "WEEKLY_HOURS", "NO_COVERAGE");

        // Un mes que ya pasó no avisa días sin personal
        long past = schedule(2020, 3, false);
        addShift(past, byType(empMember, "2020-03-02", morning)).andExpect(status().isCreated());
        assertThat(codes(body(call(get("/api/schedules/" + past + "/issues"), mgr, null)))).doesNotContain("NO_COVERAGE");
    }

    @Test
    void publishVersionsAndNotifiesEmployees() throws Exception {
        long s = schedule(2026, 12, false);
        long shiftId = body(addShift(s, byType(empMember, "2026-12-01", morning))).get("id").asLong();

        // Borrador: el empleado no lo ve
        call(get("/api/schedules/" + s), emp, null).andExpect(status().isForbidden());
        call(get("/api/schedules"), emp, null).andExpect(jsonPath("$.length()").value(0));

        call(post("/api/schedules/" + s + "/publish"), mgr, "{\"summary\":\"Primera versión\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.versionNumber").value(1));

        // La planilla completa (notas, horas pactadas, otras sucursales) es solo del encargado, también publicada
        call(get("/api/schedules/" + s), emp, null).andExpect(status().isForbidden());
        call(get("/api/schedules/" + s + "/export"), emp, null).andExpect(status().isForbidden());
        call(get("/api/schedules/" + s), mgr, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.schedule.status").value("PUBLISHED"))
                .andExpect(jsonPath("$.shifts.length()").value(1));
        call(get("/api/notifications/unread-count"), emp, null).andExpect(jsonPath("$.count").value(1));
        call(get("/api/notifications"), emp, null).andExpect(jsonPath("$[0].type").value("SCHEDULE_PUBLISHED"));
        // El empleado no puede planificar ni ver el historial interno
        addShift(s, byType(empMember, "2026-12-02", morning)).andExpect(status().isCreated()); // encargado sí
        call(post("/api/schedules/" + s + "/shifts"), emp, byType(empMember, "2026-12-04", morning)).andExpect(status().isForbidden());
        call(get("/api/schedules/" + s + "/changes"), emp, null).andExpect(status().isForbidden());

        // Modificación posterior: queda registrada, el turno pasa a MODIFIED y se notifica
        call(put("/api/schedules/" + s + "/shifts/" + shiftId), mgr, byTime(empMember, "2026-12-01", "07:00", "15:00"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("MODIFIED"));
        JsonNode changes = body(call(get("/api/schedules/" + s + "/changes"), mgr, null));
        assertThat(changes.findValuesAsString("action")).contains("SHIFT_UPDATED", "SHIFT_CREATED", "SCHEDULE_PUBLISHED", "SCHEDULE_CREATED");
        assertThat(changes.get(0).get("details").asString()).contains("06:00").contains("07:00");
        call(get("/api/notifications/unread-count"), emp, null).andExpect(jsonPath("$.count").value(3));
        // El empleado ve cuándo se modificó su turno
        JsonNode cal = body(call(get("/api/calendar?from=2026-12-01&to=2026-12-31&mine=true"), emp, null));
        for (JsonNode x : cal.get("shifts")) {
            assertThat(x.get("modifiedAt").isNull()).isEqualTo(x.get("id").asLong() != shiftId);
        }

        // Borrado después de publicar: no se elimina físicamente
        call(delete("/api/schedules/" + s + "/shifts/" + shiftId), mgr, null).andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject("select status from shifts where id = ?", String.class, shiftId)).isEqualTo("CANCELLED");
        // El historial guarda persona y día del turno borrado (para marcarlo en la planilla)
        assertThat(body(call(get("/api/schedules/" + s + "/changes"), mgr, null)).get(0).get("details").asString())
                .contains("\"date\": \"2026-12-01\"").contains("\"membershipId\": " + empMember);
        call(get("/api/schedules/" + s), mgr, null).andExpect(jsonPath("$.shifts.length()").value(1));

        // Republicar crea la versión 2; la 1 conserva la instantánea original
        call(post("/api/schedules/" + s + "/publish"), mgr, null).andExpect(jsonPath("$.versionNumber").value(2));
        // Sin cambios no hay versión nueva ni otro aviso
        long unread = body(call(get("/api/notifications/unread-count"), emp, null)).get("count").asLong();
        call(post("/api/schedules/" + s + "/publish"), mgr, null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.startsWith("No hay cambios desde la versión 2")));
        call(get("/api/notifications/unread-count"), emp, null).andExpect(jsonPath("$.count").value(unread));
        call(get("/api/schedules/" + s + "/versions"), mgr, null).andExpect(jsonPath("$.length()").value(2));
        call(get("/api/schedules/" + s + "/versions/1"), mgr, null)
                .andExpect(jsonPath("$.shifts.length()").value(1))
                .andExpect(jsonPath("$.shifts[0].startTime").value("06:00:00"))
                .andExpect(jsonPath("$.version.changeSummary").value("Primera versión"));

        call(post("/api/notifications/read-all"), emp, null).andExpect(status().isNoContent());
        call(get("/api/notifications/unread-count"), emp, null).andExpect(jsonPath("$.count").value(0));
    }

    @Test
    void batchPastesShiftsAndNotifiesOncePerPerson() throws Exception {
        long s = schedule(2026, 12, false);
        long first = body(addShift(s, byType(empMember, "2026-12-01", morning))).get("id").asLong();
        call(post("/api/schedules/" + s + "/publish"), mgr, null).andExpect(status().isOk());
        call(post("/api/notifications/read-all"), emp, null).andExpect(status().isNoContent());

        // Pegar el turno de la mañana en tres días, cambiar el primero a noche y una franja inválida (se informa y se omite)
        String pasted = """
            {"items":[
              {"shift":{"membershipId":%1$d,"workDate":"2026-12-02","shiftTypeId":%2$d}},
              {"shift":{"membershipId":%1$d,"workDate":"2026-12-03","shiftTypeId":%2$d}},
              {"shift":{"membershipId":%1$d,"workDate":"2026-12-04","shiftTypeId":%2$d,"breakStart":"10:00"}},
              {"shiftId":%3$d,"shift":{"membershipId":%1$d,"workDate":"2026-12-01","shiftTypeId":%4$d}}
            ]}""".formatted(empMember, morning, first, night);
        call(post("/api/schedules/" + s + "/shifts/batch"), mgr, pasted).andExpect(status().isOk())
                .andExpect(jsonPath("$.applied").value(3))
                .andExpect(jsonPath("$.skipped").value(1))
                .andExpect(jsonPath("$.skippedReasons[0]").value(org.hamcrest.Matchers.startsWith("Juan Pérez (04/12)")));
        JsonNode detail = body(call(get("/api/schedules/" + s), mgr, null));
        assertThat(detail.get("shifts").size()).isEqualTo(3);
        // Una sola notificación para el empleado por todo el lote; cada cambio queda en el historial
        call(get("/api/notifications/unread-count"), emp, null).andExpect(jsonPath("$.count").value(1));
        JsonNode changes = body(call(get("/api/schedules/" + s + "/changes"), mgr, null));
        assertThat(changes.findValuesAsString("action").stream().filter(a -> a.equals("SHIFT_CREATED")).count()).isEqualTo(2);

        // Borrar una selección
        List<String> ids = new ArrayList<>();
        detail.get("shifts").forEach(x -> ids.add("{\"shiftId\":" + x.get("id").asLong() + ",\"delete\":true}"));
        call(post("/api/schedules/" + s + "/shifts/batch"), mgr, "{\"items\":[" + String.join(",", ids) + "]}")
                .andExpect(jsonPath("$.applied").value(3));
        call(get("/api/schedules/" + s), mgr, null).andExpect(jsonPath("$.shifts.length()").value(0));
        // Solo encargados y con al menos un cambio
        call(post("/api/schedules/" + s + "/shifts/batch"), emp, pasted).andExpect(status().isForbidden());
        call(post("/api/schedules/" + s + "/shifts/batch"), mgr, "{\"items\":[]}").andExpect(status().isBadRequest());
    }

    @Test
    void issuesWarnWhenSomeoneWorksAlone() throws Exception {
        long other = body(call(post("/api/employees"), mgr, """
            {"firstName":"Diego","lastName":"Sosa","email":"%s"}""".formatted(email("diego")))).get("employee").get("id").asLong();
        long s = schedule(2030, 1, false);
        // Lunes 14: Juan 09-17 y Diego 13-21 ⇒ Juan solo de 9 a 13, Diego solo de 17 a 21
        addShift(s, byTime(empMember, "2030-01-14", "09:00", "17:00")).andExpect(status().isCreated());
        addShift(s, byTime(other, "2030-01-14", "13:00", "21:00")).andExpect(status().isCreated());
        // Martes 15: relevo exacto (Juan 06-14, Diego 14-22) ⇒ cada uno solo en su turno
        addShift(s, byTime(empMember, "2030-01-15", "06:00", "14:00")).andExpect(status().isCreated());
        addShift(s, byTime(other, "2030-01-15", "14:00", "22:00")).andExpect(status().isCreated());
        // Miércoles 16: Juan cortado 09-13 / 17-21 y Diego 12-18 ⇒ la pausa de Juan deja a Diego solo de 13 a 17
        addShift(s, """
            {"membershipId":%d,"workDate":"2030-01-16","startTime":"09:00","breakStart":"13:00","breakEnd":"17:00","endTime":"21:00"}"""
                .formatted(empMember)).andExpect(status().isCreated());
        addShift(s, byTime(other, "2030-01-16", "12:00", "18:00")).andExpect(status().isCreated());

        List<String> alone = new ArrayList<>();
        body(call(get("/api/schedules/" + s + "/issues"), mgr, null)).forEach(i -> {
            if (i.get("code").asString().equals("ALONE")) alone.add(i.get("message").asString());
        });
        assertThat(alone).containsExactly(
                "Juan Pérez trabaja sin compañeros el lu 14/01 de 09:00 a 13:00 (es la única persona en la sucursal).",
                "Diego Sosa trabaja sin compañeros el lu 14/01 de 17:00 a 21:00 (es la única persona en la sucursal).",
                "Juan Pérez trabaja sin compañeros el ma 15/01 de 06:00 a 14:00 (es la única persona en la sucursal).",
                "Diego Sosa trabaja sin compañeros el ma 15/01 de 14:00 a 22:00 (es la única persona en la sucursal).",
                "Juan Pérez trabaja sin compañeros el mi 16/01 de 09:00 a 12:00 (es la única persona en la sucursal).",
                "Diego Sosa trabaja sin compañeros el mi 16/01 de 13:00 a 17:00 (es la única persona en la sucursal).",
                "Juan Pérez trabaja sin compañeros el mi 16/01 de 18:00 a 21:00 (es la única persona en la sucursal).");

        // El mínimo lo define cada sucursal: con 1 no se avisa, con 3 también avisa cuando son dos
        long branch = body(call(get("/api/branches"), mgr, null)).get(0).get("id").asLong();
        String path = "/api/branches/" + branch;
        call(put(path), mgr, "{\"name\":\"Centro\",\"minStaff\":0}").andExpect(status().isBadRequest());
        call(put(path), emp, "{\"name\":\"Centro\",\"minStaff\":1}").andExpect(status().isForbidden());
        call(put(path), mgr, "{\"name\":\"Centro\",\"minStaff\":1}").andExpect(status().isOk()).andExpect(jsonPath("$.minStaff").value(1));
        assertThat(codes(body(call(get("/api/schedules/" + s + "/issues"), mgr, null)))).doesNotContain("ALONE", "UNDERSTAFFED");
        call(put(path), mgr, "{\"name\":\"Centro\"}").andExpect(jsonPath("$.minStaff").value(1)); // sin indicarlo no cambia
        call(put(path), mgr, "{\"name\":\"Centro\",\"minStaff\":3}").andExpect(status().isOk());
        List<String> few = new ArrayList<>();
        body(call(get("/api/schedules/" + s + "/issues"), mgr, null)).forEach(i -> {
            if (i.get("code").asString().equals("UNDERSTAFFED")) few.add(i.get("message").asString());
        });
        assertThat(few).containsExactly(
                "Hay 2 personas el lu 14/01 de 13:00 a 17:00 (tienen que ser 3).",
                "Hay 2 personas el mi 16/01 de 12:00 a 13:00 (tienen que ser 3).",
                "Hay 2 personas el mi 16/01 de 17:00 a 18:00 (tienen que ser 3).");
    }

    @Test
    void pastDaysDoNotWarnAboutWorkingAlone() throws Exception {
        long past = schedule(2025, 3, false);
        addShift(past, byTime(empMember, "2025-03-10", "09:00", "17:00")).andExpect(status().isCreated());
        assertThat(codes(body(call(get("/api/schedules/" + past + "/issues"), mgr, null)))).doesNotContain("ALONE");
    }

    @Test
    void draftShiftsAreDeletedPhysically() throws Exception {
        long s = schedule(2026, 12, false);
        long shiftId = body(addShift(s, byType(empMember, "2026-12-01", morning))).get("id").asLong();
        call(delete("/api/schedules/" + s + "/shifts/" + shiftId), mgr, null).andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject("select count(*) from shifts where id = ?", Integer.class, shiftId)).isZero();
    }

    @Test
    void copyWeekAndDuplicatePreviousMonth() throws Exception {
        long dec = schedule(2026, 12, false);
        // Semana lun 7 a dom 13 de diciembre
        addShift(dec, byType(empMember, "2026-12-07", morning)).andExpect(status().isCreated());
        addShift(dec, byType(empMember, "2026-12-08", morning)).andExpect(status().isCreated());
        addShift(dec, byType(empMember, "2026-12-09", dayOff)).andExpect(status().isCreated());

        call(post("/api/schedules/" + dec + "/copy"), mgr,
                "{\"sourceFrom\":\"2026-12-07\",\"sourceTo\":\"2026-12-13\",\"targetFrom\":\"2026-12-14\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.created").value(3))
                .andExpect(jsonPath("$.skipped").value(0));
        // Repetir la copia choca con lo ya copiado
        call(post("/api/schedules/" + dec + "/copy"), mgr,
                "{\"sourceFrom\":\"2026-12-07\",\"sourceTo\":\"2026-12-13\",\"targetFrom\":\"2026-12-14\"}")
                .andExpect(jsonPath("$.created").value(0))
                .andExpect(jsonPath("$.skipped").value(3));

        // Enero 2027 a partir de diciembre: respeta el día de la semana (lun 7/12 → lun 4/1)
        JsonNode jan = body(call(post("/api/schedules"), mgr, "{\"year\":2027,\"month\":1,\"copyPreviousMonth\":true}")
                .andExpect(status().isCreated()));
        assertThat(jan.get("copied").get("created").asInt()).isGreaterThan(0);
        JsonNode detail = body(call(get("/api/schedules/" + jan.get("schedule").get("id").asLong()), mgr, null));
        List<String> dates = new ArrayList<>();
        detail.get("shifts").forEach(x -> dates.add(x.get("workDate").asString()));
        assertThat(dates).contains("2027-01-04", "2027-01-05", "2027-01-11", "2027-01-12");
        assertThat(dates).allMatch(d -> d.startsWith("2027-01"));

        call(post("/api/schedules"), mgr, "{\"year\":2027,\"month\":1}").andExpect(status().isConflict());
    }

    @Test
    void schedulesAreIsolatedBetweenCompanies() throws Exception {
        long s = schedule(2026, 12, false);
        long shiftId = body(addShift(s, byType(empMember, "2026-12-01", morning))).get("id").asLong();
        String other = body(call(post("/api/auth/register"), null, """
            {"companyName":"Otra","timeZone":"UTC","firstName":"O","lastName":"T","email":"%s","password":"secreta123"}"""
                .formatted(email("otro")))).get("accessToken").asString();

        call(get("/api/schedules/" + s), other, null).andExpect(status().isNotFound());
        call(put("/api/schedules/" + s + "/shifts/" + shiftId), other, byType(empMember, "2026-12-01", morning))
                .andExpect(status().isNotFound());
        call(post("/api/schedules/" + s + "/publish"), other, null).andExpect(status().isNotFound());
        // La otra empresa no puede asignar empleados ajenos en su propio calendario
        long otherSchedule = body(call(post("/api/schedules"), other, "{\"year\":2026,\"month\":12}")).get("schedule").get("id").asLong();
        call(post("/api/schedules/" + otherSchedule + "/shifts"), other,
                "{\"membershipId\":%d,\"workDate\":\"2026-12-01\",\"startTime\":\"08:00\",\"endTime\":\"12:00\"}".formatted(empMember))
                .andExpect(status().isNotFound());
    }
}
