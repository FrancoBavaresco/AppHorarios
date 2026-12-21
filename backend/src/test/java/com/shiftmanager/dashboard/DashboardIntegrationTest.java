package com.shiftmanager.dashboard;

import com.shiftmanager.TestcontainersConfig;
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
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Inicio del dueño: cifras reales del período, filtro por sucursal, pendientes y alertas. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
class DashboardIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired JsonMapper json;
    private String s;

    private ResultActions call(MockHttpServletRequestBuilder req, String token, String content) throws Exception {
        if (token != null) req.header("Authorization", "Bearer " + token);
        if (content != null) req.contentType(MediaType.APPLICATION_JSON).content(content);
        return mvc.perform(req);
    }

    private JsonNode body(ResultActions r) throws Exception {
        return json.readTree(r.andReturn().getResponse().getContentAsString());
    }

    private JsonNode hire(String owner, String first, long branchId) throws Exception {
        return body(call(post("/api/employees"), owner, """
                {"firstName":"%s","lastName":"Test","email":"%s-%s@test.com","branchId":%d}"""
                .formatted(first, first.toLowerCase(), s, branchId)).andExpect(status().isCreated()));
    }

    private String accept(JsonNode created) throws Exception {
        String url = created.get("invitation").get("inviteUrl").asString();
        return body(call(post("/api/invitations/" + url.substring(url.lastIndexOf('/') + 1) + "/accept"), null,
                "{\"password\":\"empleado123\"}")).get("accessToken").asString();
    }

    @Test
    void summaryWithFilters() throws Exception {
        s = UUID.randomUUID().toString().substring(0, 6);
        String owner = body(call(post("/api/auth/register"), null, """
                {"companyName":"Panel %s","timeZone":"America/Argentina/Buenos_Aires","firstName":"Ana","lastName":"Dueña",
                 "email":"panel-%s@test.com","password":"secreta123"}""".formatted(s, s)).andExpect(status().isCreated()))
                .get("accessToken").asString();
        long main = body(call(get("/api/branches"), owner, null)).get(0).get("id").asLong();
        long norte = body(call(post("/api/branches"), owner, "{\"name\":\"Norte\"}").andExpect(status().isCreated())).get("id").asLong();
        JsonNode luz = hire(owner, "Luz", main), beto = hire(owner, "Beto", main), ceci = hire(owner, "Ceci", norte);
        hire(owner, "Dani", main); // invitación sin aceptar
        long luzId = luz.get("employee").get("id").asLong();
        String luzT = accept(luz);
        accept(beto);
        accept(ceci);
        long type = body(call(get("/api/shift-types"), owner, null)).get(0).get("id").asLong();

        // Calendario publicado de este mes en la principal, con un turno de Luz hoy
        LocalDate today = LocalDate.now(ZoneId.of("America/Argentina/Buenos_Aires"));
        long sched = body(call(post("/api/schedules"), owner, "{\"branchId\":%d,\"year\":%d,\"month\":%d}"
                .formatted(main, today.getYear(), today.getMonthValue())).andExpect(status().isCreated())).get("schedule").get("id").asLong();
        call(post("/api/schedules/" + sched + "/shifts"), owner,
                "{\"membershipId\":%d,\"workDate\":\"%s\",\"shiftTypeId\":%d}".formatted(luzId, today, type)).andExpect(status().isCreated());
        call(post("/api/schedules/" + sched + "/publish"), owner, "{}").andExpect(status().isOk());

        call(get("/api/dashboard"), null, null).andExpect(status().isUnauthorized());
        call(get("/api/dashboard"), luzT, null).andExpect(status().isForbidden());
        call(get("/api/dashboard?period=YEAR"), owner, null).andExpect(status().isBadRequest());
        call(get("/api/dashboard?branchId=999999"), owner, null).andExpect(status().isNotFound());

        JsonNode all = body(call(get("/api/dashboard?period=MONTH"), owner, null).andExpect(status().isOk()));
        assertThat(all.get("range").get("from").asString()).isEqualTo(today.withDayOfMonth(1).toString());
        assertThat(all.get("branches")).hasSize(2);
        JsonNode k = all.get("kpis");
        assertThat(k.get("activeEmployees").asInt()).isEqualTo(3);
        assertThat(k.get("invited").asInt()).isEqualTo(1);
        assertThat(k.get("staffToPlan").asInt()).isEqualTo(4);
        assertThat(k.get("staffWithPublished").asInt()).isEqualTo(1);
        assertThat(k.get("scheduledHours").asDouble()).isGreaterThan(0);
        assertThat(all.get("pending").get("invitations").asInt()).isEqualTo(1);
        assertThat(k.get("pendingTotal").asInt()).isEqualTo(1);
        assertThat(all.get("unscheduled")).hasSize(3);
        List<String> kinds = new ArrayList<>();
        all.get("events").forEach(e -> kinds.add(e.get("kind").asString() + "@" + e.get("branchId").asLong()));
        assertThat(kinds).contains("NO_SCHEDULE@" + norte);

        // Solo Norte: su personal, sin horas ni turnos de la principal
        JsonNode n = body(call(get("/api/dashboard?period=WEEK&branchId=" + norte), owner, null).andExpect(status().isOk()));
        assertThat(n.get("kpis").get("staffToPlan").asInt()).isEqualTo(1);
        assertThat(n.get("kpis").get("staffWithPublished").asInt()).isZero();
        assertThat(n.get("kpis").get("scheduledHours").asDouble()).isZero();
        assertThat(n.get("kpis").get("invited").asInt()).isZero();
        assertThat(n.get("planning")).hasSize(1);
        n.get("events").forEach(e -> assertThat(e.get("branchId").asLong()).isEqualTo(norte));
    }
}
