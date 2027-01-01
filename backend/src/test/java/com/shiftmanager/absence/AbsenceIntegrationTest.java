package com.shiftmanager.absence;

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
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Faltas y licencias: aviso del empleado, registro del encargado, turnos vacantes, bloqueo y horas. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
class AbsenceIntegrationTest {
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

    private String owner;
    private long main;
    private final LocalDate today = LocalDate.now(ZoneId.of("America/Argentina/Buenos_Aires"));

    @org.junit.jupiter.api.BeforeEach
    void setUp() throws Exception {
        s = UUID.randomUUID().toString().substring(0, 6);
        owner = body(call(post("/api/auth/register"), null, """
                {"companyName":"Faltas %s","timeZone":"America/Argentina/Buenos_Aires","firstName":"Ana","lastName":"Dueña",
                 "email":"faltas-%s@test.com","password":"secreta123"}""".formatted(s, s)).andExpect(status().isCreated()))
                .get("accessToken").asString();
        main = body(call(get("/api/branches"), owner, null)).get(0).get("id").asLong();
    }

    private static long id(JsonNode hired) { return hired.get("employee").get("id").asLong(); }

    private long schedule(LocalDate day) throws Exception {
        return body(call(post("/api/schedules"), owner, "{\"branchId\":%d,\"year\":%d,\"month\":%d}"
                .formatted(main, day.getYear(), day.getMonthValue())).andExpect(status().isCreated())).get("schedule").get("id").asLong();
    }

    private ResultActions shift(long schedule, long member, LocalDate day) throws Exception {
        return call(post("/api/schedules/" + schedule + "/shifts"), owner,
                "{\"membershipId\":%d,\"workDate\":\"%s\",\"startTime\":\"09:00\",\"endTime\":\"17:00\"}".formatted(member, day));
    }

    private void publish(long schedule) throws Exception {
        call(post("/api/schedules/" + schedule + "/publish"), owner, "{}").andExpect(status().isOk());
    }

    private static String absence(String extra, String kind, LocalDate from, LocalDate to) {
        return "{%s\"kind\":\"%s\",\"startsOn\":\"%s\",\"endsOn\":\"%s\",\"note\":\"Con certificado\"}".formatted(extra, kind, from, to);
    }

    @Test
    void employeeReportsAndManagerConfirmsLeavingTheShiftVacant() throws Exception {
        JsonNode luz = hire(owner, "Luz", main), beto = hire(owner, "Beto", main);
        String luzT = accept(luz), betoT = accept(beto);
        LocalDate day = today.plusMonths(2).withDayOfMonth(10);
        long sched = schedule(day);
        call(post("/api/schedules/" + sched + "/shifts"), owner, ("{\"membershipId\":%d,\"workDate\":\"%s\",\"startTime\":\"09:00\",\"endTime\":\"17:00\","
                + "\"notes\":\"Nota privada\"}").formatted(id(luz), day)).andExpect(status().isCreated());
        shift(sched, id(luz), day.plusDays(3)).andExpect(status().isCreated());
        long betoShift = body(shift(sched, id(beto), day.plusDays(1)).andExpect(status().isCreated())).get("id").asLong();
        publish(sched);

        // Avisa el empleado: motivo y fechas válidas; nada cambia hasta que se confirma
        call(post("/api/absences/report"), luzT, absence("", "NO_SHOW", day, day)).andExpect(status().isBadRequest());
        call(post("/api/absences/report"), luzT, absence("", "SICK", today.minusDays(1), day)).andExpect(status().isBadRequest());
        call(post("/api/absences/report"), luzT, absence("", "SICK", day.plusDays(1), day)).andExpect(status().isBadRequest());
        call(post("/api/absences/report"), owner, absence("", "SICK", day, day)).andExpect(status().isConflict());
        long rep = body(call(post("/api/absences/report"), luzT, absence("", "SICK", day, day.plusDays(1))).andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("REPORTED")).andExpect(jsonPath("$.shiftsInRange").value(0))).get("id").asLong();
        call(post("/api/absences/report"), luzT, absence("", "SICK", day, day)).andExpect(status().isConflict()); // se pisa
        call(get("/api/schedules/" + sched), owner, null).andExpect(jsonPath("$.absences.length()").value(0));
        call(get("/api/dashboard?period=MONTH"), owner, null).andExpect(jsonPath("$.pending.absences").value(1));
        // El aviso al encargado no dice el motivo
        call(get("/api/notifications"), owner, null).andExpect(jsonPath("$[0].type").value("ABSENCE_REPORTED"));
        assertThat(call(get("/api/notifications"), owner, null).andReturn().getResponse().getContentAsString()).doesNotContain("SICK", "certificado", "nfermedad");

        // Permisos: el empleado no confirma ni lista; otro empleado no la ve
        call(post("/api/absences/" + rep + "/confirm"), luzT, "{}").andExpect(status().isForbidden());
        call(get("/api/absences"), luzT, null).andExpect(status().isForbidden());
        call(post("/api/absences/" + rep + "/cancel"), betoT, null).andExpect(status().isNotFound());

        call(get("/api/absences?status=REPORTED"), owner, null).andExpect(jsonPath("$[0].shiftsInRange").value(1));
        call(post("/api/absences/" + rep + "/confirm"), owner, "{\"freeShifts\":true}").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED")).andExpect(jsonPath("$.shiftsInRange").value(0));
        JsonNode detail = body(call(get("/api/schedules/" + sched), owner, null).andExpect(jsonPath("$.absences.length()").value(1)));
        int vacant = 0, own = 0;
        for (JsonNode x : detail.get("shifts")) {
            if (x.get("membershipId").isNull()) {
                vacant++;
                assertThat(x.get("notes").isNull()).isTrue(); // la nota era de Luz: no queda para quien lo cubra
            }
            else if (x.get("membershipId").asLong() == id(luz)) own++;
        }
        assertThat(vacant).isEqualTo(1);
        assertThat(own).isEqualTo(1); // el de tres días después no se toca

        // Esos días no admiten turnos, ni nuevos ni por cambio de persona
        shift(sched, id(luz), day).andExpect(status().isConflict());
        call(put("/api/schedules/" + sched + "/shifts/" + betoShift), owner, "{\"membershipId\":%d,\"workDate\":\"%s\",\"startTime\":\"09:00\",\"endTime\":\"17:00\"}"
                .formatted(id(luz), day.plusDays(1))).andExpect(status().isConflict());

        // Confirmada: solo el encargado la anula; ahí vuelve a poder tener turnos
        call(post("/api/absences/" + rep + "/cancel"), luzT, null).andExpect(status().isConflict());
        call(post("/api/absences/" + rep + "/cancel"), owner, null).andExpect(status().isOk());
        shift(sched, id(luz), day.plusDays(1)).andExpect(status().isCreated());

        // Otra empresa no la ve
        String other = body(call(post("/api/auth/register"), null, """
                {"companyName":"Otra","timeZone":"America/Argentina/Buenos_Aires","firstName":"O","lastName":"O","email":"otra-%s@test.com","password":"secreta123"}""".formatted(s))).get("accessToken").asString();
        call(post("/api/absences/" + rep + "/cancel"), other, null).andExpect(status().isNotFound());
        call(post("/api/absences"), other, absence("\"membershipId\":" + id(luz) + ",", "SICK", day, day)).andExpect(status().isNotFound());
    }

    /** Un día no es ausencia y vacaciones a la vez: se pregunta, y si se acepta esos días se descuentan de las vacaciones. */
    @Test
    void anAbsenceOverApprovedVacationTakesThoseDaysOut() throws Exception {
        JsonNode luz = hire(owner, "Luz", main);
        String luzT = accept(luz), who = "\"membershipId\":" + id(luz) + ",", over = who + "\"overVacation\":true,";
        LocalDate d = today.plusMonths(2).withDayOfMonth(5);
        long period = body(call(post("/api/vacations/periods"), owner, "{\"name\":\"Verano\",\"startsOn\":\"%s\",\"endsOn\":\"%s\"}"
                .formatted(d, d.plusDays(40))).andExpect(status().isCreated())).get("id").asLong();
        String ask = "{\"periodId\":%d,\"startsOn\":\"%s\",\"endsOn\":\"%s\"}";
        long v = body(call(post("/api/vacations"), luzT, ask.formatted(period, d, d.plusDays(13))).andExpect(status().isCreated())).get("id").asLong();
        call(post("/api/vacations/" + v + "/approve"), owner, "{}").andExpect(status().isOk());

        call(post("/api/absences"), owner, absence(who, "SICK", d.plusDays(4), d.plusDays(5))).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ON_VACATION"));
        call(get("/api/vacations/mine"), luzT, null).andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].days").value(14));
        // En el medio: quedan dos tramos aprobados
        call(post("/api/absences"), owner, absence(over, "SICK", d.plusDays(4), d.plusDays(5))).andExpect(status().isCreated());
        call(get("/api/vacations/mine"), luzT, null).andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].startsOn").value(d.plusDays(6).toString())).andExpect(jsonPath("$[0].endsOn").value(d.plusDays(13).toString()))
                .andExpect(jsonPath("$[0].status").value("APPROVED"))
                .andExpect(jsonPath("$[1].startsOn").value(d.toString())).andExpect(jsonPath("$[1].endsOn").value(d.plusDays(3).toString()));
        // Avisada por la persona: se pregunta al confirmar. Tapa el primer tramo entero y el comienzo del segundo no
        long rep = body(call(post("/api/absences/report"), luzT, absence("", "SICK", d, d.plusDays(3))).andExpect(status().isCreated())).get("id").asLong();
        call(post("/api/absences/" + rep + "/confirm"), owner, "{}").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ON_VACATION"));
        call(post("/api/absences/" + rep + "/confirm"), owner, "{\"overVacation\":true}").andExpect(status().isOk());
        call(get("/api/vacations/mine"), luzT, null).andExpect(jsonPath("$[1].status").value("CANCELLED")).andExpect(jsonPath("$[0].status").value("APPROVED"));
        call(post("/api/absences"), owner, absence(over, "SICK", d.plusDays(6), d.plusDays(6))).andExpect(status().isCreated());
        call(get("/api/vacations/mine"), luzT, null).andExpect(jsonPath("$[0].startsOn").value(d.plusDays(7).toString()));

        // Al revés: no se aprueban vacaciones sobre una ausencia confirmada
        long w = body(call(post("/api/vacations"), luzT, ask.formatted(period, d.plusDays(20), d.plusDays(25))).andExpect(status().isCreated())).get("id").asLong();
        call(post("/api/absences"), owner, absence(who, "LEAVE", d.plusDays(25), d.plusDays(26))).andExpect(status().isCreated());
        call(post("/api/vacations/" + w + "/approve"), owner, "{}").andExpect(status().isConflict());
    }

    /** Fichar está en pausa: tampoco se puede llamando al servidor. */
    @Test
    void clockingInIsOffByDefault() throws Exception {
        String luzT = accept(hire(owner, "Luz", main));
        call(post("/api/clock/in"), luzT, null).andExpect(status().isNotFound());
        call(get("/api/clock"), luzT, null).andExpect(status().isNotFound());
    }

    @Test
    void keptShiftsRaiseAnAlertAndRejectingChangesNothing() throws Exception {
        JsonNode luz = hire(owner, "Luz", main);
        String luzT = accept(luz);
        LocalDate day = today.plusMonths(2).withDayOfMonth(10);
        long sched = schedule(day);
        shift(sched, id(luz), day).andExpect(status().isCreated());
        long a = body(call(post("/api/absences"), owner, absence("\"membershipId\":" + id(luz) + ",", "LEAVE", day, day))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.shiftsInRange").value(1))).get("id").asLong();
        assertThat(call(get("/api/schedules/" + sched + "/issues"), owner, null).andReturn().getResponse().getContentAsString()).contains("ABSENCE_SHIFT");
        // Corregir las fechas la saca de ese día
        call(put("/api/absences/" + a), owner, absence("", "LEAVE", day.plusDays(1), day.plusDays(4))).andExpect(status().isOk())
                .andExpect(jsonPath("$.days").value(4)).andExpect(jsonPath("$.shiftsInRange").value(0));
        assertThat(call(get("/api/schedules/" + sched + "/issues"), owner, null).andReturn().getResponse().getContentAsString()).doesNotContain("ABSENCE_SHIFT");
        call(put("/api/absences/" + a), luzT, absence("", "LEAVE", day, day)).andExpect(status().isForbidden());

        long rep = body(call(post("/api/absences/report"), luzT, absence("", "PERSONAL", day, day)).andExpect(status().isCreated())).get("id").asLong();
        call(post("/api/absences/" + rep + "/reject"), owner, "{\"comment\":\"Ese día te necesito\"}").andExpect(status().isOk());
        call(get("/api/absences/mine"), luzT, null).andExpect(jsonPath("$[?(@.id==" + rep + ")].status").value("REJECTED"));
        shift(sched, id(luz), day.plusDays(6)).andExpect(status().isCreated());

        // Dar de baja a la persona anula lo que no empezó
        call(post("/api/employees/" + id(luz) + "/deactivate"), owner, null).andExpect(status().isOk());
        call(get("/api/absences?status=CONFIRMED"), owner, null).andExpect(jsonPath("$.length()").value(0));
    }

    /** Lanza las dos respuestas a la vez y devuelve los códigos, ordenados. */
    private java.util.List<Integer> atOnce(String a, String b) throws Exception {
        return atOnce(() -> post(a).content("{}"), () -> post(b).content("{}"));
    }

    private java.util.List<Integer> atOnce(java.util.function.Supplier<MockHttpServletRequestBuilder> a,
                                           java.util.function.Supplier<MockHttpServletRequestBuilder> b) throws Exception {
        var go = new java.util.concurrent.CountDownLatch(1);
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var codes = new java.util.ArrayList<java.util.concurrent.Future<Integer>>();
            for (var req : java.util.List.of(a, b)) codes.add(pool.submit(() -> {
                go.await();
                return call(req.get().contentType(MediaType.APPLICATION_JSON), owner, null).andReturn().getResponse().getStatus();
            }));
            go.countDown();
            return java.util.stream.Stream.of(codes.get(0).get(), codes.get(1).get()).sorted().toList();
        }
    }

    @Test
    void onlyOneOfTwoSimultaneousDecisionsIsSaved() throws Exception {
        JsonNode luz = hire(owner, "Luz", main), beto = hire(owner, "Beto", main);
        String luzT = accept(luz), betoT = accept(beto);
        LocalDate day = today.plusMonths(2).withDayOfMonth(10);
        long sched = schedule(day);
        long period = body(call(post("/api/vacations/periods"), owner, "{\"name\":\"P\",\"startsOn\":\"%s\",\"endsOn\":\"%s\"}"
                .formatted(day, day.plusDays(30)))).get("id").asLong();
        long[] mine = new long[5], theirs = new long[5];
        for (int i = 0; i < 5; i++) {
            mine[i] = body(shift(sched, id(luz), day.plusDays(2 * i)).andExpect(status().isCreated())).get("id").asLong();
            theirs[i] = body(shift(sched, id(beto), day.plusDays(2 * i + 1)).andExpect(status().isCreated())).get("id").asLong();
        }
        publish(sched);
        for (int i = 0; i < 5; i++) {
            long a = body(call(post("/api/absences/report"), luzT, absence("", "SICK", today.plusDays(i), today.plusDays(i)))
                    .andExpect(status().isCreated())).get("id").asLong();
            assertThat(atOnce("/api/absences/" + a + "/confirm", "/api/absences/" + a + "/reject")).containsExactly(200, 409);

            LocalDate from = day.plusDays(15 + i);
            long v = body(call(post("/api/vacations"), luzT, "{\"periodId\":%d,\"startsOn\":\"%s\",\"endsOn\":\"%s\"}".formatted(period, from, from))
                    .andExpect(status().isCreated())).get("id").asLong();
            assertThat(atOnce("/api/vacations/" + v + "/approve", "/api/vacations/" + v + "/reject")).containsExactly(200, 409);

            long o = body(call(post("/api/overtime"), luzT, "{\"workDate\":\"%s\",\"startTime\":\"20:00\",\"endTime\":\"21:00\"}".formatted(today.minusDays(i + 1))))
                    .get("id").asLong();
            assertThat(atOnce("/api/overtime/" + o + "/approve", "/api/overtime/" + o + "/reject")).containsExactly(200, 409);

            long w = body(call(post("/api/swaps"), luzT, "{\"requesterShiftId\":%d,\"targetShiftId\":%d}".formatted(mine[i], theirs[i]))
                    .andExpect(status().isCreated())).get("id").asLong();
            call(post("/api/swaps/" + w + "/accept"), betoT, null).andExpect(status().isOk());
            assertThat(atOnce("/api/swaps/" + w + "/approve", "/api/swaps/" + w + "/decline")).containsExactly(200, 409);
            // El estado del pedido y los turnos cuentan lo mismo
            boolean approved = body(call(get("/api/swaps/mine"), luzT, null)).valueStream()
                    .filter(x -> x.get("id").asLong() == w).findFirst().orElseThrow().get("status").asString().equals("APPROVED");
            final long shiftId = mine[i];
            long holder = body(call(get("/api/schedules/" + sched), owner, null)).get("shifts").valueStream()
                    .filter(x -> x.get("id").asLong() == shiftId).findFirst().orElseThrow().get("membershipId").asLong();
            assertThat(holder).isEqualTo(approved ? id(beto) : id(luz));
        }
    }

    @Test
    void reassigningTellsEachPersonOnlyTheirOwnNotes() throws Exception {
        JsonNode luz = hire(owner, "Luz", main), beto = hire(owner, "Beto", main);
        String luzT = accept(luz), betoT = accept(beto);
        LocalDate day = today.plusMonths(2).withDayOfMonth(10);
        long sched = schedule(day);
        String shift = "{\"membershipId\":%d,\"workDate\":\"%s\",\"startTime\":\"09:00\",\"endTime\":\"17:00\",\"notes\":\"%s\"}";
        long x = body(call(post("/api/schedules/" + sched + "/shifts"), owner, shift.formatted(id(luz), day, "nota-luz"))
                .andExpect(status().isCreated())).get("id").asLong();
        publish(sched);
        call(put("/api/schedules/" + sched + "/shifts/" + x), owner, shift.formatted(id(beto), day, "nota-beto")).andExpect(status().isOk());
        assertThat(call(get("/api/notifications"), luzT, null).andReturn().getResponse().getContentAsString())
                .contains("Se quitó un turno", "nota-luz").doesNotContain("nota-beto", "Beto");
        assertThat(call(get("/api/notifications"), betoT, null).andReturn().getResponse().getContentAsString())
                .contains("Se agregó un turno", "nota-beto").doesNotContain("nota-luz", "Luz");
    }

    @Test
    void promotingToManagerLeavesTheirFutureShiftsVacant() throws Exception {
        JsonNode luz = hire(owner, "Luz", main);
        accept(luz);
        LocalDate past = today.minusDays(2), day = today.plusMonths(2).withDayOfMonth(10);
        long old = schedule(past), sched = schedule(day);
        shift(old, id(luz), past).andExpect(status().isCreated());
        shift(sched, id(luz), day).andExpect(status().isCreated());
        publish(sched);
        call(put("/api/employees/" + id(luz)), owner, "{\"firstName\":\"Luz\",\"lastName\":\"Test\",\"role\":\"MANAGER\"}").andExpect(status().isOk());
        call(get("/api/schedules/" + sched), owner, null).andExpect(jsonPath("$.shifts.length()").value(1))
                .andExpect(jsonPath("$.shifts[0].membershipId").isEmpty());
        call(get("/api/schedules/" + old), owner, null).andExpect(jsonPath("$.shifts[0].membershipId").value(id(luz))); // lo trabajado no se toca
    }

    /** Al pasar a encargado se cierran también sus vacaciones y avisos: si no, ocupan el lugar de otros. */
    @Test
    void promotingToManagerClosesVacationsAndAbsences() throws Exception {
        JsonNode luz = hire(owner, "Luz", main), beto = hire(owner, "Beto", main);
        String luzT = accept(luz), betoT = accept(beto);
        LocalDate d = today.plusMonths(2);
        long period = body(call(post("/api/vacations/periods"), owner, "{\"name\":\"P\",\"startsOn\":\"%s\",\"endsOn\":\"%s\"}"
                .formatted(today, d.plusDays(40)))).get("id").asLong();
        String ask = "{\"periodId\":%d,\"startsOn\":\"%s\",\"endsOn\":\"%s\"}".formatted(period, d, d.plusDays(6));
        long v = body(call(post("/api/vacations"), luzT, ask).andExpect(status().isCreated())).get("id").asLong();
        call(post("/api/vacations/" + v + "/approve"), owner, "{}").andExpect(status().isOk());
        call(post("/api/absences/report"), luzT, absence("", "SICK", today, today)).andExpect(status().isCreated());
        call(post("/api/vacations"), betoT, ask).andExpect(status().isConflict());

        call(put("/api/employees/" + id(luz)), owner, "{\"firstName\":\"Luz\",\"lastName\":\"Test\",\"role\":\"MANAGER\"}").andExpect(status().isOk());
        call(get("/api/vacations?status=CANCELLED"), owner, null).andExpect(jsonPath("$[0].id").value(v));
        call(get("/api/absences?status=REPORTED"), owner, null).andExpect(jsonPath("$.length()").value(0));
        call(get("/api/notifications"), luzT, null).andExpect(jsonPath("$[0].type").value("VACATION_CANCELLED"));
        call(post("/api/vacations"), betoT, ask).andExpect(status().isCreated());
    }

    /** Las horas extras aprobadas no conviven con vacaciones ni ausencias; las que ya hizo antes de irse, sí. */
    @Test
    void vacationsAndAbsencesDoNotCoverApprovedOvertime() throws Exception {
        JsonNode luz = hire(owner, "Luz", main);
        String luzT = accept(luz), who = "\"membershipId\":" + id(luz) + ",";
        String extra = "{\"membershipId\":%d,\"workDate\":\"%s\",\"startTime\":\"09:00\",\"endTime\":\"11:00\"}";
        LocalDate d = today.plusDays(10), past = today.minusDays(3);
        long o = body(call(post("/api/overtime/entries"), owner, extra.formatted(id(luz), d)).andExpect(status().isCreated())).get("id").asLong();
        long period = body(call(post("/api/vacations/periods"), owner, "{\"name\":\"P\",\"startsOn\":\"%s\",\"endsOn\":\"%s\"}"
                .formatted(d.minusDays(2), d.plusDays(5)))).get("id").asLong();
        long v = body(call(post("/api/vacations"), luzT, "{\"periodId\":%d,\"startsOn\":\"%s\",\"endsOn\":\"%s\"}"
                .formatted(period, d.minusDays(1), d.plusDays(1))).andExpect(status().isCreated())).get("id").asLong();
        call(post("/api/vacations/" + v + "/approve"), owner, "{}").andExpect(status().isConflict());
        call(post("/api/absences"), owner, absence(who, "SICK", d, d)).andExpect(status().isConflict());
        long rep = body(call(post("/api/absences/report"), luzT, absence("", "SICK", d, d)).andExpect(status().isCreated())).get("id").asLong();
        call(post("/api/absences/" + rep + "/confirm"), owner, "{}").andExpect(status().isConflict());
        call(post("/api/overtime/" + o + "/cancel"), owner, null).andExpect(status().isOk());
        call(post("/api/absences/" + rep + "/reject"), owner, "{}").andExpect(status().isOk());
        call(post("/api/vacations/" + v + "/approve"), owner, "{}").andExpect(status().isOk());

        call(post("/api/overtime/entries"), owner, extra.formatted(id(luz), past)).andExpect(status().isCreated());
        call(post("/api/absences"), owner, absence(who, "NO_SHOW", past, past)).andExpect(status().isConflict());
        call(post("/api/absences"), owner, absence(who, "SICK", past.minusDays(1), past)).andExpect(status().isConflict());
        call(post("/api/absences"), owner, absence(who, "SICK", past, past)).andExpect(status().isCreated()); // trabajó y se fue
    }

    /** Las horas registradas no se mudan con el turno, y dos correcciones a la vez no quedan en la misma franja. */
    @Test
    void recordedHoursStayWithWhoWorkedThem() throws Exception {
        JsonNode luz = hire(owner, "Luz", main), beto = hire(owner, "Beto", main);
        LocalDate day = today.minusDays(2);
        long sched = schedule(day), x = body(shift(sched, id(luz), day).andExpect(status().isCreated())).get("id").asLong();
        publish(sched);
        long w = body(call(post("/api/work-records"), owner, "{\"shiftId\":" + x + "}").andExpect(status().isCreated())).get("id").asLong();
        String edit = "{\"membershipId\":%s,\"workDate\":\"%s\",\"startTime\":\"%s\",\"endTime\":\"17:00\"}", url = "/api/schedules/" + sched + "/shifts/" + x;
        call(put(url), owner, edit.formatted(id(beto), day, "09:00")).andExpect(status().isConflict());
        call(put(url), owner, edit.formatted("null", day, "09:00")).andExpect(status().isConflict());
        call(put(url), owner, edit.formatted(id(luz), day, "10:00")).andExpect(status().isOk()); // las horas sí se corrigen
        call(delete("/api/work-records/" + w), owner, null).andExpect(status().is2xxSuccessful());
        call(put(url), owner, edit.formatted(id(beto), day, "09:00")).andExpect(status().isOk());

        String loose = "{\"membershipId\":%d,\"workDate\":\"%s\",\"startTime\":\"%s\",\"endTime\":\"%s\"}";
        for (int i = 0; i < 5; i++) {
            LocalDate d = day.minusDays(i);
            long a = body(call(post("/api/work-records"), owner, loose.formatted(id(luz), d, "06:00", "07:00")).andExpect(status().isCreated())).get("id").asLong();
            long b = body(call(post("/api/work-records"), owner, loose.formatted(id(luz), d, "07:00", "08:00")).andExpect(status().isCreated())).get("id").asLong();
            String same = "{\"startTime\":\"12:00\",\"endTime\":\"14:00\"}";
            assertThat(atOnce(() -> put("/api/work-records/" + a).content(same), () -> put("/api/work-records/" + b).content(same))).containsExactly(200, 409);
        }
    }

    @Test
    void aMissedPastShiftCountsAsAbsentNotAsUnrecorded() throws Exception {
        JsonNode luz = hire(owner, "Luz", main);
        accept(luz);
        LocalDate day = today.minusDays(2);
        long sched = schedule(day);
        long shiftId = body(shift(sched, id(luz), day).andExpect(status().isCreated())).get("id").asLong();
        publish(sched);
        String stats = "/api/statistics/employees/" + id(luz) + "?year=" + day.getYear() + "&month=" + day.getMonthValue();
        call(get(stats), owner, null).andExpect(jsonPath("$.summary.unrecordedShifts").value(1)).andExpect(jsonPath("$.summary.absentShifts").value(0));

        String who = "\"membershipId\":" + id(luz) + ",\"freeShifts\":true,";
        call(post("/api/absences"), owner, absence(who, "NO_SHOW", day, today.plusDays(1))).andExpect(status().isBadRequest());
        call(post("/api/absences"), owner, absence(who, "NO_SHOW", day, day)).andExpect(status().isCreated());

        // El turno sigue siendo suyo (ya empezó) y figura ausente: no es una hora «sin registrar» ni se confirma en bloque
        String sheet = "/api/work-records?from=" + day + "&to=" + day;
        call(get(sheet), owner, null).andExpect(jsonPath("$.rows[0].attendance.status").value("ABSENT"))
                .andExpect(jsonPath("$.totals.pending").value(0)).andExpect(jsonPath("$.totals.absent").value(1));
        call(get(stats), owner, null).andExpect(jsonPath("$.summary.unrecordedShifts").value(0)).andExpect(jsonPath("$.summary.absentShifts").value(1))
                .andExpect(jsonPath("$.summary.absentHours").value(8.0));
        call(post("/api/work-records/confirm"), owner, "{\"shiftIds\":[" + shiftId + "]}").andExpect(jsonPath("$.created").value(0)).andExpect(jsonPath("$.skipped").value(1));
        // Trabajó una parte: se carga con su horario
        call(post("/api/work-records"), owner, "{\"shiftId\":%d,\"startTime\":\"09:00\",\"endTime\":\"11:00\"}".formatted(shiftId)).andExpect(status().isCreated());
        call(get(stats), owner, null).andExpect(jsonPath("$.summary.absentShifts").value(0)).andExpect(jsonPath("$.summary.workedHours").value(2.0));
    }
}
