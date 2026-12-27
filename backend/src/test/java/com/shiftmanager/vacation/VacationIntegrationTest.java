package com.shiftmanager.vacation;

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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Vacaciones: períodos, pedidos con cupo por sucursal, aprobación y conexión con la planilla. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
class VacationIntegrationTest {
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

    private ResultActions ask(String token, long period, String from, String to) throws Exception {
        return call(post("/api/vacations"), token,
                "{\"periodId\":%d,\"startsOn\":\"%s\",\"endsOn\":\"%s\",\"note\":\"Viaje\"}".formatted(period, from, to));
    }

    @Test
    void requestApproveAndSchedule() throws Exception {
        s = UUID.randomUUID().toString().substring(0, 6);
        String owner = body(call(post("/api/auth/register"), null, """
                {"companyName":"Vacas %s","timeZone":"America/Argentina/Buenos_Aires","firstName":"Ana","lastName":"Dueña",
                 "email":"vacas-%s@test.com","password":"secreta123"}""".formatted(s, s)).andExpect(status().isCreated()))
                .get("accessToken").asString();
        long main = body(call(get("/api/branches"), owner, null)).get(0).get("id").asLong();
        long norte = body(call(post("/api/branches"), owner, "{\"name\":\"Norte\"}").andExpect(status().isCreated())).get("id").asLong();
        JsonNode luz = hire(owner, "Luz", main), beto = hire(owner, "Beto", main), ceci = hire(owner, "Ceci", norte);
        long luzId = luz.get("employee").get("id").asLong();
        String luzT = accept(luz), betoT = accept(beto), ceciT = accept(ceci);

        // Solo el encargado o el dueño abre períodos
        String verano = "{\"name\":\"Verano\",\"startsOn\":\"2030-01-01\",\"endsOn\":\"2030-03-31\",\"maxDays\":14}";
        call(post("/api/vacations/periods"), luzT, verano).andExpect(status().isForbidden());
        long period = body(call(post("/api/vacations/periods"), owner, verano).andExpect(status().isCreated())).get("id").asLong();
        call(get("/api/vacations/board"), luzT, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.periods.length()").value(1)).andExpect(jsonPath("$.maxOnVacation").value(1));

        // Pedido dentro del período; el dueño no pide por acá
        long luzReq = body(ask(luzT, period, "2030-01-10", "2030-01-20").andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING")).andExpect(jsonPath("$.days").value(11))).get("id").asLong();
        ask(owner, period, "2030-02-01", "2030-02-05").andExpect(status().isConflict());
        ask(luzT, period, "2030-04-01", "2030-04-05").andExpect(status().isBadRequest());   // fuera del período
        ask(luzT, period, "2030-02-01", "2030-02-20").andExpect(status().isBadRequest());   // más de 14 días
        ask(luzT, period, "2030-01-18", "2030-01-22").andExpect(status().isConflict());     // se pisa con el suyo

        // Misma sucursal: un pendiente ya ocupa el lugar. Otra sucursal: sin límite. Días seguidos: sí.
        ask(betoT, period, "2030-01-15", "2030-01-25").andExpect(status().isConflict());
        ask(ceciT, period, "2030-01-15", "2030-01-25").andExpect(status().isCreated());
        long betoReq = body(ask(betoT, period, "2030-01-21", "2030-01-30").andExpect(status().isCreated())).get("id").asLong();

        // El empleado ve los días ocupados de su sucursal, sin nombres
        String board = call(get("/api/vacations/board"), betoT, null).andReturn().getResponse().getContentAsString();
        assertThat(json.readTree(board).get("occupied")).hasSize(2);
        assertThat(board).doesNotContain("Luz");

        // Un turno antes de aprobar: al aprobar se avisa y queda la alerta
        long type = body(call(get("/api/shift-types"), owner, null)).get(0).get("id").asLong();
        long sched = body(call(post("/api/schedules"), owner, "{\"branchId\":%d,\"year\":2030,\"month\":1}".formatted(main))
                .andExpect(status().isCreated())).get("schedule").get("id").asLong();
        String shift = "{\"membershipId\":%d,\"workDate\":\"%s\",\"shiftTypeId\":%d}";
        call(post("/api/schedules/" + sched + "/shifts"), owner, shift.formatted(luzId, "2030-01-12", type)).andExpect(status().isCreated());
        call(get("/api/vacations?status=PENDING&branchId=" + main), owner, null)
                .andExpect(jsonPath("$[?(@.id == %d)].shiftsInRange".formatted(luzReq)).value(1));
        call(post("/api/vacations/" + luzReq + "/approve"), luzT, "{}").andExpect(status().isForbidden());
        call(post("/api/vacations/" + luzReq + "/approve"), owner, "{\"comment\":\"Que la pases bien\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("APPROVED"));
        call(post("/api/vacations/" + luzReq + "/approve"), owner, "{}").andExpect(status().isConflict());

        List<String> codes = new ArrayList<>();
        body(call(get("/api/schedules/" + sched + "/issues"), owner, null)).forEach(i -> codes.add(i.get("code").asString()));
        assertThat(codes).contains("VACATION_SHIFT");
        call(get("/api/schedules/" + sched), owner, null).andExpect(jsonPath("$.vacations.length()").value(1));
        // Ya aprobadas: no se le pueden asignar turnos esos días
        call(post("/api/schedules/" + sched + "/shifts"), owner, shift.formatted(luzId, "2030-01-13", type)).andExpect(status().isConflict());

        // Quedó un turno encima de vacaciones aprobadas: el encargado lo libera después
        call(post("/api/vacations/" + luzReq + "/free-shifts"), luzT, null).andExpect(status().isForbidden());
        call(post("/api/vacations/" + luzReq + "/free-shifts"), owner, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.shiftsInRange").value(0));
        call(get("/api/schedules/" + sched), owner, null)
                .andExpect(jsonPath("$.shifts[?(@.workDate == '2030-01-12')].membershipId").value((Object) null));

        // Al aprobar liberando: publicado, los turnos de esos días quedan vacantes, los francos se quitan y el resto sigue
        long betoId = beto.get("employee").get("id").asLong();
        for (String day : List.of("2030-01-20", "2030-01-22", "2030-01-31")) {
            call(post("/api/schedules/" + sched + "/shifts"), owner, shift.formatted(betoId, day, type)).andExpect(status().isCreated());
        }
        call(post("/api/schedules/" + sched + "/shifts"), owner, "{\"membershipId\":%d,\"workDate\":\"2030-01-23\",\"dayOff\":true}"
                .formatted(betoId)).andExpect(status().isCreated());
        call(post("/api/schedules/" + sched + "/publish"), owner, "{}").andExpect(status().isOk());
        call(post("/api/vacations/" + betoReq + "/free-shifts"), owner, null).andExpect(status().isConflict());   // pendiente
        call(post("/api/vacations/" + betoReq + "/approve"), owner, "{\"freeShifts\":true}").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED")).andExpect(jsonPath("$.shiftsInRange").value(0));
        List<String> left = new ArrayList<>();
        body(call(get("/api/calendar?from=2030-01-01&to=2030-01-31&mine=true"), betoT, null)).get("shifts")
                .forEach(x -> left.add(x.get("workDate").asString()));
        assertThat(left).containsExactly("2030-01-20", "2030-01-31");
        assertThat(call(get("/api/notifications"), betoT, null).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8))
                .contains("Ya no tenés turnos esos días");
        call(post("/api/vacations/" + betoReq + "/cancel"), owner, null).andExpect(jsonPath("$.status").value("CANCELLED"));
        betoReq = body(ask(betoT, period, "2030-02-10", "2030-02-12").andExpect(status().isCreated())).get("id").asLong();

        // Cancelar: el empleado solo lo pendiente; el encargado también lo aprobado
        call(post("/api/vacations/" + luzReq + "/cancel"), luzT, null).andExpect(status().isConflict());
        call(post("/api/vacations/" + betoReq + "/cancel"), luzT, null).andExpect(status().isNotFound());
        call(post("/api/vacations/" + betoReq + "/cancel"), betoT, null).andExpect(jsonPath("$.status").value("CANCELLED"));
        call(get("/api/vacations/mine"), luzT, null).andExpect(jsonPath("$[0].reviewComment").value("Que la pases bien"));

        // Cupo configurable: con 2 por sucursal, Beto ya puede superponerse con Luz
        call(put("/api/vacations/capacity/" + main), luzT, "{\"maxOnVacation\":2}").andExpect(status().isForbidden());
        call(put("/api/vacations/capacity/" + main), owner, "{\"maxOnVacation\":2}").andExpect(jsonPath("$.maxOnVacation").value(2));
        ask(betoT, period, "2030-01-15", "2030-01-25").andExpect(status().isCreated());

        // Período cerrado: no se aceptan pedidos nuevos
        call(post("/api/vacations/periods/" + period + "/close"), owner, null).andExpect(jsonPath("$.active").value(false));
        ask(ceciT, period, "2030-03-01", "2030-03-05").andExpect(status().isConflict());
        call(get("/api/vacations/board"), ceciT, null).andExpect(jsonPath("$.periods.length()").value(0));
    }
}
