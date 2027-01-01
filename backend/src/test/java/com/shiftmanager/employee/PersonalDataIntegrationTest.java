package com.shiftmanager.employee;

import com.shiftmanager.TestcontainersConfig;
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

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Pedido y borrado de datos personales: no queda ningún rastro en la base y el resto de la empresa no cambia. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
class PersonalDataIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired JsonMapper json;
    @Autowired JdbcTemplate db;
    private String s, owner;
    private long branch;
    private final LocalDate today = LocalDate.now(ZoneId.of("America/Argentina/Buenos_Aires"));

    record Person(long id, String token) {}

    private ResultActions call(MockHttpServletRequestBuilder req, String token, String content) throws Exception {
        if (token != null) req.header("Authorization", "Bearer " + token);
        if (content != null) req.contentType(MediaType.APPLICATION_JSON).content(content);
        return mvc.perform(req);
    }

    private JsonNode body(ResultActions r) throws Exception {
        return json.readTree(r.andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
    }

    private String register(String company, String email) throws Exception {
        return body(call(post("/api/auth/register"), null, """
                {"companyName":"%s","timeZone":"America/Argentina/Buenos_Aires","firstName":"Olga","lastName":"Dueña",
                 "email":"%s","password":"secreta123"}""".formatted(company, email)).andExpect(status().isCreated())).get("accessToken").asString();
    }

    private Person hire(String by, String first, String last, String email, String role) throws Exception {
        JsonNode c = body(call(post("/api/employees"), by, """
                {"firstName":"%s","lastName":"%s","email":"%s","role":"%s"}""".formatted(first, last, email, role)).andExpect(status().isCreated()));
        String url = c.get("invitation").get("inviteUrl").asString();
        JsonNode in = body(call(post("/api/invitations/" + url.substring(url.lastIndexOf('/') + 1) + "/accept"), null, "{\"password\":\"empleado123\"}")
                .andExpect(status().isOk()));
        return new Person(c.get("employee").get("id").asLong(), in.get("accessToken").asString());
    }

    @BeforeEach
    void setUp() throws Exception {
        s = UUID.randomUUID().toString().substring(0, 6);
        owner = register("Datos " + s, "olga-" + s + "@test.com");
        branch = body(call(get("/api/branches"), owner, null)).get(0).get("id").asLong();
    }

    private long shift(long schedule, long member, LocalDate day, String note) throws Exception {
        return body(call(post("/api/schedules/" + schedule + "/shifts"), owner, """
                {"membershipId":%d,"workDate":"%s","startTime":"09:00","endTime":"17:00","notes":"%s"}""".formatted(member, day, note))
                .andExpect(status().isCreated())).get("id").asLong();
    }

    private void erase(String by, long id, int expected) throws Exception {
        call(post("/api/employees/" + id + "/erase"), by, null).andExpect(status().is(expected));
    }

    /** Busca un texto en todas las columnas de texto y JSON de la base. */
    private List<String> whereIs(String text) {
        List<String> found = new ArrayList<>();
        db.query("""
                select table_name as t, column_name as c from information_schema.columns
                where table_schema = 'public' and data_type in ('text', 'character varying', 'jsonb')""", rs -> {
            String t = rs.getString("t"), c = rs.getString("c");
            Long n = db.queryForObject("select count(*) from " + t + " where position(? in " + c + "::text) > 0", Long.class, text);
            if (n != null && n > 0) found.add(t + "." + c);
        });
        return found;
    }

    @Test
    void erasingLeavesNoTraceAndKeepsTheSchedule() throws Exception {
        String last = "Paz" + s, mail = "ana-" + s + "@test.com";
        Person ana = hire(owner, "Ana", last, mail, "EMPLOYEE");
        // Un nombre que empieza igual: no se tiene que tocar
        Person other = hire(owner, "Ana", last + "os", "otra-" + s + "@test.com", "EMPLOYEE");
        call(put("/api/employees/" + ana.id()), owner, """
                {"firstName":"Anita","lastName":"Vieja%s","role":"EMPLOYEE","work":{"phone":"11 5555 %s","notes":"Ficha%s"}}"""
                .formatted(s, "1234", s)).andExpect(status().isOk());
        call(put("/api/employees/" + ana.id()), owner, """
                {"firstName":"Ana","lastName":"%s","role":"EMPLOYEE","work":{"phone":"11 5555 1234","employeeCode":"C%s"}}"""
                .formatted(last, s)).andExpect(status().isOk());

        LocalDate day = today.plusMonths(1).withDayOfMonth(10);
        long schedule = body(call(post("/api/schedules"), owner, "{\"branchId\":%d,\"year\":%d,\"month\":%d}"
                .formatted(branch, day.getYear(), day.getMonthValue())).andExpect(status().isCreated())).get("schedule").get("id").asLong();
        long hers = shift(schedule, ana.id(), day, "Medico" + s);
        long theirs = shift(schedule, other.id(), day.plusDays(1), "Ajena" + s);
        call(post("/api/schedules/" + schedule + "/publish"), owner, "{}").andExpect(status().isOk());
        // El turno pasa a otra persona: la nota queda solo en el historial
        call(put("/api/schedules/" + schedule + "/shifts/" + hers), owner, """
                {"membershipId":%d,"workDate":"%s","startTime":"09:00","endTime":"17:00"}""".formatted(other.id(), day)).andExpect(status().isOk());
        call(post("/api/absences/report"), ana.token(), "{\"kind\":\"SICK\",\"startsOn\":\"%s\",\"endsOn\":\"%s\",\"note\":\"Angina%s\"}"
                .formatted(today, today, s)).andExpect(status().isCreated());

        // Pedido: con contraseña, una sola vez, y le llega al dueño
        call(post("/api/account/erasure-request"), ana.token(), "{\"password\":\"otra\"}").andExpect(status().isBadRequest());
        call(post("/api/account/erasure-request"), ana.token(), "{\"password\":\"empleado123\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.erasureRequestedAt").isNotEmpty());
        call(post("/api/account/erasure-request"), ana.token(), "{\"password\":\"empleado123\"}").andExpect(status().isConflict());
        call(get("/api/notifications"), owner, null).andExpect(jsonPath("$[0].type").value("ERASURE_REQUESTED"))
                .andExpect(jsonPath("$[0].entityId").value(ana.id()));
        call(delete("/api/account/erasure-request"), ana.token(), null).andExpect(jsonPath("$.erasureRequestedAt").isEmpty());

        assertThat(whereIs("Medico" + s)).isNotEmpty();
        erase(owner, ana.id(), 409); // sigue activa
        call(post("/api/employees/" + ana.id() + "/deactivate"), owner, null).andExpect(status().isOk());
        erase(ana.token(), ana.id(), 401);
        erase(register("Ajena " + s, "ajena-" + s + "@test.com"), ana.id(), 404);
        call(post("/api/employees/" + ana.id() + "/erase"), owner, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("Persona")).andExpect(jsonPath("$.erased").value(true))
                .andExpect(jsonPath("$.phone").isEmpty());

        for (String secret : List.of(mail, "Anita", "Vieja" + s, "Ficha" + s, "C" + s, "Medico" + s, "Angina" + s)) {
            assertThat(whereIs(secret)).as(secret).isEmpty();
        }
        assertThat(db.queryForObject("select count(*) from audit_logs where details::text like ?", Long.class, "%Ana " + last + " %")).isZero();
        assertThat(db.queryForObject("select kind from absences where membership_id = ?", String.class, ana.id())).isEqualTo("PERSONAL");
        assertThat(db.queryForObject("select count(*) from audit_logs where entity_type = 'Absence' and details ? 'kind' and (details ->> 'membershipId')::bigint = "
                .replace(" ? ", " ?? ") + ana.id(), Long.class)).isZero();
        // La versión publicada conserva el turno, sin nombre; lo de la otra persona sigue igual
        String snapshot = db.queryForObject("select snapshot::text from schedule_versions where schedule_id = ?", String.class, schedule);
        assertThat(snapshot).contains("Persona borrada " + ana.id(), "Ana " + last + "os", "Ajena" + s);
        call(get("/api/employees/" + other.id()), owner, null).andExpect(jsonPath("$.lastName").value(last + "os"));
        assertThat(db.queryForObject("select notes from shifts where id = ?", String.class, theirs)).isEqualTo("Ajena" + s);
        call(get("/api/schedules/" + schedule), owner, null).andExpect(status().isOk());
        call(get("/api/schedules/" + schedule + "/changes"), owner, null).andExpect(status().isOk());

        // Ya no se puede entrar, reactivar, editar ni borrar de nuevo; el correo queda libre
        call(post("/api/auth/login"), null, "{\"email\":\"%s\",\"password\":\"empleado123\"}".formatted(mail)).andExpect(status().isUnauthorized());
        call(post("/api/employees/" + ana.id() + "/activate"), owner, null).andExpect(status().isConflict());
        erase(owner, ana.id(), 409);
        hire(owner, "Ana", last, mail, "EMPLOYEE");
    }

    @Test
    void anAccountUsedInAnotherCompanyStaysIntact() throws Exception {
        String mail = "mara-" + s + "@test.com", second = register("Segunda " + s, "segunda-" + s + "@test.com");
        Person mara = hire(owner, "Mara", "Doble" + s, mail, "MANAGER");
        // Hizo algo como encargada: el historial de esta empresa tampoco la nombra
        Person beto = hire(mara.token(), "Beto", "B" + s, "beto-" + s + "@test.com", "EMPLOYEE");
        Person there = hire2(second, mail);
        erase(owner, mara.id(), 409); // activa
        call(post("/api/employees/" + mara.id() + "/deactivate"), owner, null).andExpect(status().isOk());
        erase(owner, mara.id(), 200);

        JsonNode history = body(call(get("/api/employees/" + beto.id() + "/history"), owner, null));
        assertThat(history.toString()).contains("Persona borrada " + mara.id()).doesNotContain("Doble" + s);
        call(get("/api/employees?includeInactive=true"), owner, null)
                .andExpect(jsonPath("$[?(@.email == '%s')]".formatted(mail)).isEmpty());
        call(get("/api/employees/" + there.id()), second, null).andExpect(jsonPath("$.email").value(mail))
                .andExpect(jsonPath("$.lastName").value("Doble" + s)).andExpect(jsonPath("$.erased").value(false));
        call(post("/api/auth/login"), null, "{\"email\":\"%s\",\"password\":\"empleado123\"}".formatted(mail)).andExpect(status().isOk());
    }

    private Person hire2(String by, String mail) throws Exception {
        return hire(by, "Mara", "Doble" + s, mail, "EMPLOYEE");
    }

    @Test
    void onlyTheOwnerErasesAManagerAndTheOwnerCannotAskForIt() throws Exception {
        Person one = hire(owner, "Uno", "U" + s, "uno-" + s + "@test.com", "MANAGER");
        Person two = hire(owner, "Dos", "D" + s, "dos-" + s + "@test.com", "MANAGER");
        call(post("/api/employees/" + two.id() + "/deactivate"), owner, null).andExpect(status().isOk());
        erase(one.token(), two.id(), 403);
        erase(owner, two.id(), 200);
        call(post("/api/account/erasure-request"), owner, "{\"password\":\"secreta123\"}").andExpect(status().isConflict());
        // El pedido de un encargado le llega solo al dueño
        call(post("/api/account/erasure-request"), one.token(), "{\"password\":\"empleado123\"}").andExpect(status().isOk());
        call(get("/api/notifications/unread-count"), one.token(), null).andExpect(jsonPath("$.count").value(0));
    }
}
