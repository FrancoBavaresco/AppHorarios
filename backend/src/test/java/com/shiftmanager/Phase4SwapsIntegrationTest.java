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

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Fase 4: RF-05 consulta de horarios y RF-06 intercambio de turnos. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
class Phase4SwapsIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired JsonMapper json;

    String mgr, ana, beto, caro;
    long anaId, betoId, caroId;
    long morning, afternoon, dayOff;
    long feb; // calendario publicado de febrero 2027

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

    private String[] hire(String first) throws Exception {
        JsonNode c = body(call(post("/api/employees"), mgr, """
            {"firstName":"%s","lastName":"Test","email":"%s"}""".formatted(first, email(first.toLowerCase()))));
        String url = c.get("invitation").get("inviteUrl").asString();
        String token = body(call(post("/api/invitations/" + url.substring(url.lastIndexOf('/') + 1) + "/accept"), null,
                "{\"password\":\"empleado123\"}")).get("accessToken").asString();
        return new String[]{token, c.get("employee").get("id").asString()};
    }

    private long shift(long schedule, long member, String date, long type) throws Exception {
        return body(call(post("/api/schedules/" + schedule + "/shifts"), mgr,
                "{\"membershipId\":%d,\"workDate\":\"%s\",\"shiftTypeId\":%d,\"notes\":\"nota privada\"}".formatted(member, date, type))
                .andExpect(status().isCreated())).get("id").asLong();
    }

    private ResultActions requestSwap(String token, long mine, long theirs) throws Exception {
        return call(post("/api/swaps"), token, "{\"requesterShiftId\":%d,\"targetShiftId\":%d,\"message\":\"¿Me cambiás?\"}".formatted(mine, theirs));
    }

    private long unread(String token) throws Exception {
        return body(call(get("/api/notifications/unread-count"), token, null)).get("count").asLong();
    }

    private List<String> titles(String token) throws Exception {
        List<String> out = new ArrayList<>();
        body(call(get("/api/notifications"), token, null)).forEach(n -> out.add(n.get("type").asString()));
        return out;
    }

    @BeforeEach
    void setUp() throws Exception {
        mgr = body(call(post("/api/auth/register"), null, """
            {"companyName":"Bar","timeZone":"America/Argentina/Buenos_Aires","firstName":"Eva","lastName":"Encargada",
             "email":"%s","password":"secreta123"}""".formatted(email("mgr")))).get("accessToken").asString();
        String[] a = hire("Ana"), b = hire("Beto"), c = hire("Caro");
        ana = a[0]; anaId = Long.parseLong(a[1]);
        beto = b[0]; betoId = Long.parseLong(b[1]);
        caro = c[0]; caroId = Long.parseLong(c[1]);
        morning = typeId("Mañana");
        afternoon = typeId("Tarde");
        dayOff = typeId("Franco");
        feb = body(call(post("/api/schedules"), mgr, "{\"year\":2027,\"month\":2}")).get("schedule").get("id").asLong();
    }

    private void publish(long schedule) throws Exception {
        call(post("/api/schedules/" + schedule + "/publish"), mgr, "{}").andExpect(status().isOk());
    }

    // ------------------------------------------------------------------ RF-05

    @Test
    void employeesSeePublishedCalendarsWithLimitedData() throws Exception {
        long s = shift(feb, anaId, "2027-02-01", morning);
        shift(feb, betoId, "2027-02-01", afternoon);
        String range = "?from=2027-02-01&to=2027-02-28";
        // Borrador: el empleado no ve nada
        call(get("/api/calendar" + range), ana, null).andExpect(status().isOk()).andExpect(jsonPath("$.shifts.length()").value(0));
        call(get("/api/calendar" + range), mgr, null).andExpect(jsonPath("$.shifts.length()").value(2));
        // Aviso de «Mi horario»: un borrador no cuenta como próximo turno
        call(get("/api/calendar/mine/around?date=2027-01-10"), ana, null).andExpect(jsonPath("$.next").isEmpty());
        publish(feb);
        call(get("/api/calendar/mine/around?date=2027-01-10"), ana, null)
                .andExpect(jsonPath("$.next").value("2027-02-01")).andExpect(jsonPath("$.previous").isEmpty());
        call(get("/api/calendar/mine/around?date=2027-03-01"), ana, null)
                .andExpect(jsonPath("$.next").isEmpty()).andExpect(jsonPath("$.previous").value("2027-02-01"));

        JsonNode all = body(call(get("/api/calendar" + range), ana, null).andExpect(status().isOk()));
        assertThat(all.get("shifts").size()).isEqualTo(2);
        assertThat(all.get("people").get(0).get("me").asBoolean()).isTrue();
        assertThat(all.get("people").get(0).has("email")).isFalse();
        for (JsonNode x : all.get("shifts")) {
            boolean mine = x.get("mine").asBoolean();
            assertThat(x.get("notes").isNull()).isEqualTo(!mine); // las observaciones ajenas no se ven
            assertThat(x.get("swappable").asBoolean()).isTrue();
            assertThat(x.get("branchName").asString()).isEqualTo("Sucursal principal");
        }
        call(get("/api/calendar" + range + "&mine=true"), ana, null)
                .andExpect(jsonPath("$.shifts.length()").value(1))
                .andExpect(jsonPath("$.shifts[0].id").value(s));
        call(get("/api/calendar" + range + "&membershipId=" + betoId), ana, null)
                .andExpect(jsonPath("$.shifts.length()").value(1))
                .andExpect(jsonPath("$.shifts[0].employeeName").value("Beto Test"));

        call(get("/api/calendar?from=2027-02-01&to=2027-05-01"), ana, null).andExpect(status().isBadRequest());
        call(get("/api/calendar?from=2027-02-10&to=2027-02-01"), ana, null).andExpect(status().isBadRequest());
        call(get("/api/calendar"), ana, null).andExpect(status().isBadRequest());
    }

    // ------------------------------------------------------------------ RF-06

    @Test
    void fullSwapFlowExchangesShiftsAndNotifiesEveryone() throws Exception {
        long anaShift = shift(feb, anaId, "2027-02-03", morning);
        long betoShift = shift(feb, betoId, "2027-02-04", afternoon);
        publish(feb);
        long betoUnread = unread(beto), mgrUnread = unread(mgr);

        long id = body(requestSwap(ana, anaShift, betoShift).andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING_PEER"))
                .andExpect(jsonPath("$.canCancel").value(true))).get("id").asLong();
        assertThat(unread(beto)).isEqualTo(betoUnread + 1);
        call(get("/api/swaps/mine"), beto, null).andExpect(jsonPath("$[0].canAccept").value(true));

        // Nadie más que Beto responde; el encargado todavía no puede decidir
        call(post("/api/swaps/" + id + "/accept"), ana, null).andExpect(status().isForbidden());
        call(post("/api/swaps/" + id + "/accept"), caro, null).andExpect(status().isNotFound());
        call(post("/api/swaps/" + id + "/approve"), mgr, null).andExpect(status().isConflict());

        call(post("/api/swaps/" + id + "/accept"), beto, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING_MANAGER"));
        assertThat(unread(mgr)).isEqualTo(mgrUnread + 1);
        call(get("/api/swaps?pending=true"), mgr, null).andExpect(jsonPath("$[0].canDecide").value(true));
        call(post("/api/swaps/" + id + "/approve"), ana, null).andExpect(status().isForbidden());

        call(post("/api/swaps/" + id + "/approve"), mgr, "{\"comment\":\"Ok\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.managerName").value("Eva Encargada"));
        assertThat(titles(ana)).contains("SWAP_APPROVED");
        assertThat(titles(beto)).contains("SWAP_APPROVED");

        // Cada uno quedó con el turno del otro, marcado como intercambiado
        JsonNode anaMine = body(call(get("/api/calendar?from=2027-02-01&to=2027-02-28&mine=true"), ana, null));
        assertThat(anaMine.get("shifts").get(0).get("id").asLong()).isEqualTo(betoShift);
        assertThat(anaMine.get("shifts").get(0).get("status").asString()).isEqualTo("SWAPPED");
        assertThat(anaMine.get("shifts").get(0).get("swappable").asBoolean()).isFalse();
        call(get("/api/schedules/" + feb + "/changes"), mgr, null)
                .andExpect(jsonPath("$[?(@.action=='SHIFT_SWAPPED')]").exists());

        // Un turno ya intercambiado no se vuelve a ofrecer
        requestSwap(ana, betoShift, anaShift).andExpect(status().isConflict());
    }

    @Test
    void rejectionsCancellationsAndValidation() throws Exception {
        long anaShift = shift(feb, anaId, "2027-02-03", morning);
        long betoShift = shift(feb, betoId, "2027-02-04", afternoon);
        long caroShift = shift(feb, caroId, "2027-02-05", morning);
        long draft = body(call(post("/api/schedules"), mgr, "{\"year\":2027,\"month\":3}")).get("schedule").get("id").asLong();
        long draftShift = shift(draft, betoId, "2027-03-02", morning);
        publish(feb);

        requestSwap(ana, betoShift, anaShift).andExpect(status().isBadRequest());   // no es su turno
        requestSwap(ana, anaShift, anaShift).andExpect(status().isBadRequest());
        requestSwap(ana, anaShift, draftShift).andExpect(status().isConflict());    // borrador

        long r1 = body(requestSwap(ana, anaShift, betoShift)).get("id").asLong();
        requestSwap(ana, anaShift, betoShift).andExpect(status().isConflict());     // duplicada
        call(post("/api/swaps/" + r1 + "/reject"), beto, null).andExpect(jsonPath("$.status").value("PEER_REJECTED"));
        assertThat(titles(ana)).contains("SWAP_PEER_REJECTED");
        call(post("/api/swaps/" + r1 + "/cancel"), ana, null).andExpect(status().isConflict());

        long r2 = body(requestSwap(ana, anaShift, caroShift)).get("id").asLong();
        call(post("/api/swaps/" + r2 + "/cancel"), caro, null).andExpect(status().isForbidden());
        call(post("/api/swaps/" + r2 + "/cancel"), ana, null).andExpect(jsonPath("$.status").value("CANCELLED"));

        long r3 = body(requestSwap(ana, anaShift, caroShift)).get("id").asLong();
        call(post("/api/swaps/" + r3 + "/accept"), caro, null).andExpect(status().isOk());
        call(post("/api/swaps/" + r3 + "/decline"), mgr, "{\"comment\":\"Falta personal\"}")
                .andExpect(jsonPath("$.status").value("MANAGER_REJECTED"))
                .andExpect(jsonPath("$.managerComment").value("Falta personal"));
        call(get("/api/swaps"), ana, null).andExpect(status().isForbidden());
        call(get("/api/swaps/mine"), ana, null).andExpect(jsonPath("$.length()").value(3));
    }

    @Test
    void incompatibleSwapsAreNeverBothApproved() throws Exception {
        long anaShift = shift(feb, anaId, "2027-02-03", morning);
        long betoShift = shift(feb, betoId, "2027-02-04", afternoon);
        long caroShift = shift(feb, caroId, "2027-02-05", afternoon);
        publish(feb);
        long toBeto = body(requestSwap(ana, anaShift, betoShift)).get("id").asLong();
        long toCaro = body(requestSwap(ana, anaShift, caroShift)).get("id").asLong();
        call(post("/api/swaps/" + toBeto + "/accept"), beto, null).andExpect(status().isOk());
        call(post("/api/swaps/" + toCaro + "/accept"), caro, null).andExpect(status().isOk());

        call(post("/api/swaps/" + toBeto + "/approve"), mgr, null).andExpect(status().isOk());
        call(post("/api/swaps/" + toCaro + "/approve"), mgr, null).andExpect(status().isConflict());
        call(get("/api/swaps/mine"), caro, null).andExpect(jsonPath("$[0].status").value("INVALIDATED"));
        assertThat(titles(caro)).contains("SWAP_INVALIDATED");
    }

    @Test
    void managerChangesInvalidatePendingSwapsAndInfeasibleSwapsAreRejected() throws Exception {
        long anaShift = shift(feb, anaId, "2027-02-03", morning);
        long betoShift = shift(feb, betoId, "2027-02-04", afternoon);
        long betoSameDay = shift(feb, betoId, "2027-02-03", afternoon); // 14-22 el mismo día del de Ana
        long caroOff = shift(feb, caroId, "2027-02-03", dayOff);
        publish(feb);

        long id = body(requestSwap(ana, anaShift, betoShift)).get("id").asLong();
        // Encargado modifica el turno de Beto después de publicar ⇒ la solicitud queda sin efecto
        call(put("/api/schedules/" + feb + "/shifts/" + betoShift), mgr,
                "{\"membershipId\":%d,\"workDate\":\"2027-02-04\",\"startTime\":\"15:00\",\"endTime\":\"23:00\"}".formatted(betoId))
                .andExpect(status().isOk());
        call(get("/api/swaps/mine"), ana, null).andExpect(jsonPath("$[0].status").value("INVALIDATED"));
        call(post("/api/swaps/" + id + "/accept"), beto, null).andExpect(status().isConflict());

        // Ana (06-14) por el franco de Caro el mismo día: Ana quedaría con franco y Caro con 06-14 ⇒ válido
        requestSwap(ana, anaShift, caroOff).andExpect(status().isCreated());
        // Mismo día: Ana toma el 14-22 de Beto y Beto el 06-14 de Ana (cada uno cede el suyo) ⇒ válido
        requestSwap(ana, anaShift, betoSameDay).andExpect(status().isCreated());
        // Caro con franco el 03 no puede tomar un turno de trabajo ese día
        long caroWork = shift(feb, caroId, "2027-02-10", morning);
        requestSwap(caro, caroWork, betoSameDay).andExpect(status().isConflict());
    }
}
