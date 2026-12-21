package com.shiftmanager.scheduling;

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

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Página «Alertas»: alertas del mes por sucursal, con las mismas reglas que el editor. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
class AlertsIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired JsonMapper json;

    private ResultActions call(MockHttpServletRequestBuilder req, String token, String content) throws Exception {
        if (token != null) req.header("Authorization", "Bearer " + token);
        if (content != null) req.contentType(MediaType.APPLICATION_JSON).content(content);
        return mvc.perform(req);
    }

    private JsonNode body(ResultActions r) throws Exception {
        return json.readTree(r.andReturn().getResponse().getContentAsString());
    }

    @Test
    void monthAlertsByBranch() throws Exception {
        String s = UUID.randomUUID().toString().substring(0, 6);
        String mgr = body(call(post("/api/auth/register"), null, """
                {"companyName":"Alertas %s","timeZone":"America/Argentina/Buenos_Aires","firstName":"Ana","lastName":"Dueña",
                 "email":"alertas-%s@test.com","password":"secreta123"}""".formatted(s, s)).andExpect(status().isCreated()))
                .get("accessToken").asString();
        long main = body(call(get("/api/branches"), mgr, null)).get(0).get("id").asLong();
        long norte = body(call(post("/api/branches"), mgr, "{\"name\":\"Norte\"}").andExpect(status().isCreated())).get("id").asLong();
        long type = body(call(get("/api/shift-types"), mgr, null)).get(0).get("id").asLong();

        long sched = body(call(post("/api/schedules"), mgr, "{\"branchId\":%d,\"year\":2027,\"month\":8}".formatted(main))
                .andExpect(status().isCreated())).get("schedule").get("id").asLong();
        call(post("/api/schedules/" + sched + "/shifts"), mgr,
                "{\"membershipId\":null,\"workDate\":\"2027-08-10\",\"shiftTypeId\":%d}".formatted(type)).andExpect(status().isCreated());

        call(get("/api/alerts?year=2027&month=8"), null, null).andExpect(status().isUnauthorized());
        call(get("/api/alerts?year=2027&month=13"), mgr, null).andExpect(status().isBadRequest());

        JsonNode res = body(call(get("/api/alerts?year=2027&month=8"), mgr, null).andExpect(status().isOk()));
        assertThat(res.get("branches")).hasSize(2);
        JsonNode mainAlerts = null, norteAlerts = null;
        for (JsonNode b : res.get("branches")) {
            if (b.get("branchId").asLong() == main) mainAlerts = b;
            if (b.get("branchId").asLong() == norte) norteAlerts = b;
        }
        assertThat(mainAlerts.get("scheduleId").asLong()).isEqualTo(sched);
        assertThat(mainAlerts.get("status").asString()).isEqualTo("DRAFT");
        List<String> codes = new ArrayList<>();
        mainAlerts.get("issues").forEach(i -> codes.add(i.get("code").asString()));
        assertThat(codes).contains("VACANT_SHIFT", "NO_COVERAGE");
        // Mismas alertas que el editor
        assertThat(body(call(get("/api/schedules/" + sched + "/issues"), mgr, null))).hasSize(codes.size());
        // Sucursal sin calendario ese mes: sin alertas
        assertThat(norteAlerts.get("scheduleId").isNull()).isTrue();
        assertThat(norteAlerts.get("issues")).isEmpty();
    }
}
