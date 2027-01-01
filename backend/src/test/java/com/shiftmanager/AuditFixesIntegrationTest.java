package com.shiftmanager;

import com.shiftmanager.notification.Mailer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Arreglos de la auditoría del 23/12/2026: un test por hallazgo. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
class AuditFixesIntegrationTest {
    static final ZoneId ZONE = ZoneId.of("America/Argentina/Buenos_Aires");
    static final String PASSWORD = "empleado123";

    @Autowired MockMvc mvc;
    @Autowired JsonMapper json;
    @Autowired JdbcTemplate db;
    @MockitoBean Mailer mailer;

    final LocalDate today = LocalDate.now(ZONE);
    String s, owner;
    long branch, type;

    private ResultActions call(MockHttpServletRequestBuilder req, String token, String content) throws Exception {
        if (token != null) req.header("Authorization", "Bearer " + token);
        if (content != null) req.contentType(MediaType.APPLICATION_JSON).content(content);
        return mvc.perform(req);
    }

    private JsonNode body(ResultActions r) throws Exception {
        return json.readTree(r.andReturn().getResponse().getContentAsString());
    }

    private ResultActions register(String email, String password) throws Exception {
        return call(post("/api/auth/register"), null, """
            {"companyName":"Auditoría","timeZone":"America/Argentina/Buenos_Aires","firstName":"Ana","lastName":"Dueña",
             "email":"%s","password":"%s"}""".formatted(email, password));
    }

    private record Person(String token, long id, String email) {}

    private Person hire(String first, String role) throws Exception {
        String email = first.toLowerCase() + "-" + s + "@test.com";
        JsonNode c = body(call(post("/api/employees"), owner, """
            {"firstName":"%s","lastName":"Test","email":"%s","role":"%s"}""".formatted(first, email, role)).andExpect(status().isCreated()));
        String url = c.get("invitation").get("inviteUrl").asString();
        String token = body(call(post("/api/invitations/" + url.substring(url.lastIndexOf('/') + 1) + "/accept"), null,
                "{\"password\":\"" + PASSWORD + "\"}")).get("accessToken").asString();
        return new Person(token, c.get("employee").get("id").asLong(), email);
    }

    private long schedule(LocalDate month) throws Exception {
        return body(call(post("/api/schedules"), owner, "{\"branchId\":%d,\"year\":%d,\"month\":%d}"
                .formatted(branch, month.getYear(), month.getMonthValue())).andExpect(status().isCreated())).get("schedule").get("id").asLong();
    }

    private void publish(long schedule) throws Exception {
        call(post("/api/schedules/" + schedule + "/publish"), owner, "{}").andExpect(status().isOk());
    }

    private ResultActions shift(long schedule, long member, LocalDate day, String from, String to) throws Exception {
        return call(post("/api/schedules/" + schedule + "/shifts"), owner,
                "{\"membershipId\":%d,\"workDate\":\"%s\",\"startTime\":\"%s\",\"endTime\":\"%s\",\"notes\":\"Trae la llave\"}".formatted(member, day, from, to));
    }

    private static String overtime(String extra, LocalDate day, String from, String to) {
        return "{%s\"workDate\":\"%s\",\"startTime\":\"%s\",\"endTime\":\"%s\"}".formatted(extra, day, from, to);
    }

    /** Lanza la misma petición varias veces a la vez y devuelve los códigos de respuesta. */
    private List<Integer> together(int times, Callable<ResultActions> request) throws Exception {
        var go = new CountDownLatch(1);
        List<Integer> out = new ArrayList<>();
        try (var pool = Executors.newFixedThreadPool(times)) {
            List<Future<Integer>> all = new ArrayList<>();
            for (int i = 0; i < times; i++) all.add(pool.submit(() -> {
                go.await();
                return request.call().andReturn().getResponse().getStatus();
            }));
            go.countDown();
            for (var f : all) out.add(f.get());
        }
        return out;
    }

    @BeforeEach
    void setUp() throws Exception {
        s = UUID.randomUUID().toString().substring(0, 8);
        owner = body(register("duena-" + s + "@test.com", "secreta123").andExpect(status().isCreated())).get("accessToken").asString();
        branch = body(call(get("/api/branches"), owner, null)).get(0).get("id").asLong();
        type = body(call(get("/api/shift-types"), owner, null)).get(0).get("id").asLong();
    }

    @Test
    void managersDoNotApproveTheirOwnOvertimeAndItCountsAsPending() throws Exception {
        Person eva = hire("Eva", "MANAGER"), luz = hire("Luz", "EMPLOYEE");
        LocalDate day = today.minusDays(5);
        long own = body(call(post("/api/overtime"), eva.token(), overtime("", day, "18:00", "20:00")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.canReview").value(false))).get("id").asLong();
        call(post("/api/overtime"), luz.token(), overtime("", day, "18:00", "20:00")).andExpect(status().isCreated());

        call(post("/api/overtime/" + own + "/approve"), eva.token(), null).andExpect(status().isForbidden());
        call(post("/api/overtime/entries"), eva.token(), overtime("\"membershipId\":" + eva.id() + ",", day, "21:00", "22:00"))
                .andExpect(status().isForbidden());
        // Inicio: cada uno ve lo que puede resolver
        call(get("/api/dashboard"), eva.token(), null).andExpect(jsonPath("$.pending.overtime").value(1));
        call(get("/api/dashboard"), owner, null).andExpect(jsonPath("$.pending.overtime").value(2))
                .andExpect(jsonPath("$.kpis.pendingTotal").value(2));
        call(post("/api/overtime/" + own + "/approve"), owner, null).andExpect(status().isOk());
    }

    /** Publicar un horario sin turnos avisaba a todos por nada; vaciar uno ya publicado sí se publica. */
    @Test
    void anEmptyScheduleIsNotPublished() throws Exception {
        Person luz = hire("Luz", "EMPLOYEE");
        LocalDate month = today.plusMonths(3).withDayOfMonth(1);
        long sch = schedule(month);
        call(post("/api/schedules/" + sch + "/publish"), owner, "{}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("no tiene turnos")));
        call(get("/api/notifications/unread-count"), luz.token(), null).andExpect(jsonPath("$.count").value(0));
        long id = body(shift(sch, luz.id(), month, "08:00", "12:00").andExpect(status().isCreated())).get("id").asLong();
        publish(sch);
        call(delete("/api/schedules/" + sch + "/shifts/" + id), owner, null).andExpect(status().isNoContent());
        publish(sch);
    }

    @Test
    void absurdDatesAreInvalidNotConflicts() throws Exception {
        String period = "{\"name\":\"Verano\",\"startsOn\":\"%s\",\"endsOn\":\"%s\"}";
        for (String end : List.of("+99999-01-31", "+999999999-01-31", "2201-01-01", "2027-02-31")) {
            call(post("/api/vacations/periods"), owner, period.formatted("2027-01-01", end)).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.startsWith("Fecha inválida")));
        }
        call(post("/api/vacations/periods"), owner, period.formatted("2027-01-01", "2027-01-31")).andExpect(status().is2xxSuccessful());
        call(get("/api/overtime?from=-999999999-01-01&to=+999999999-12-31".replace("+", "%2B")), owner, null).andExpect(status().isBadRequest());
    }

    @Test
    void deactivatingFreesFutureShiftsAndVacations() throws Exception {
        Person luz = hire("Luz", "EMPLOYEE"), beto = hire("Beto", "EMPLOYEE");
        LocalDate month = today.plusMonths(2).withDayOfMonth(1);
        long sched = schedule(month);
        shift(sched, luz.id(), month, "09:00", "17:00").andExpect(status().isCreated());
        call(post("/api/schedules/" + sched + "/shifts"), owner,
                "{\"membershipId\":%d,\"workDate\":\"%s\",\"dayOff\":true}".formatted(luz.id(), month.plusDays(1))).andExpect(status().isCreated());
        publish(sched);
        long period = body(call(post("/api/vacations/periods"), owner, "{\"name\":\"P\",\"startsOn\":\"%s\",\"endsOn\":\"%s\"}"
                .formatted(month, month.plusDays(27))).andExpect(status().isCreated())).get("id").asLong();
        String ask = "{\"periodId\":%d,\"startsOn\":\"%s\",\"endsOn\":\"%s\"}".formatted(period, month.plusDays(10), month.plusDays(15));
        call(post("/api/vacations"), luz.token(), ask).andExpect(status().isCreated());
        call(post("/api/vacations"), beto.token(), ask).andExpect(status().isConflict()); // cupo lleno

        call(post("/api/employees/" + luz.id() + "/deactivate"), owner, null).andExpect(status().isOk());

        JsonNode shifts = body(call(get("/api/schedules/" + sched), owner, null)).get("shifts");
        assertThat(shifts).hasSize(1); // el franco se quitó; el turno quedó para cubrir
        assertThat(shifts.get(0).get("membershipId").isNull()).isTrue();
        assertThat(shifts.get(0).get("startTime").asString()).startsWith("09:00");
        call(get("/api/schedules/" + sched + "/changes"), owner, null).andExpect(jsonPath("$[?(@.action=='SHIFT_UPDATED')]").exists());
        call(post("/api/vacations"), beto.token(), ask).andExpect(status().isCreated()); // el lugar quedó libre
    }

    @Test
    void changingTheTimeZoneKeepsLocalTimes() throws Exception {
        Person luz = hire("Luz", "EMPLOYEE");
        LocalDate month = today.plusMonths(2).withDayOfMonth(1);
        long sched = schedule(month);
        shift(sched, luz.id(), month, "09:00", "17:00").andExpect(status().isCreated());
        LocalDate day = today.minusDays(3);
        call(post("/api/overtime/entries"), owner, overtime("\"membershipId\":" + luz.id() + ",", day, "18:00", "20:00")).andExpect(status().isCreated());

        call(put("/api/company"), owner, "{\"name\":\"Auditoría\",\"timeZone\":\"Europe/Madrid\"}").andExpect(status().isOk());

        JsonNode x = body(call(get("/api/schedules/" + sched), owner, null)).get("shifts").get(0);
        assertThat(x.get("startTime").asString()).startsWith("09:00");
        assertThat(x.get("endTime").asString()).startsWith("17:00");
        JsonNode o = body(call(get("/api/overtime"), owner, null)).get(0);
        assertThat(o.get("startTime").asString()).startsWith("18:00");
        assertThat(o.get("workDate").asString()).isEqualTo(day.toString());
    }

    @Test
    void aShiftThatHasNotStartedCannotBeConfirmed() throws Exception {
        Person luz = hire("Luz", "EMPLOYEE");
        LocalTime now = LocalTime.now(ZONE);
        // Turno de hoy que empieza dentro de un rato; cerca de medianoche no se puede armar, y mañana sirve igual
        boolean late = now.isAfter(LocalTime.of(22, 30));
        LocalDate day = late ? today.plusDays(1) : today;
        LocalTime start = late ? LocalTime.of(9, 0) : now.plusHours(1).withSecond(0).withNano(0);
        long sched = schedule(day);
        long id = body(shift(sched, luz.id(), day, start.toString(), start.plusHours(4).toString()).andExpect(status().isCreated())).get("id").asLong();
        publish(sched);
        call(post("/api/work-records/confirm"), owner, "{\"shiftIds\":[%d]}".formatted(id))
                .andExpect(jsonPath("$.created").value(0)).andExpect(jsonPath("$.skipped").value(1));
        call(get("/api/work-records?from=" + day + "&to=" + day), owner, null).andExpect(jsonPath("$.rows.length()").value(0));
    }

    @Test
    void managersDoNotTransferTheOwner() throws Exception {
        Person eva = hire("Eva", "MANAGER"), luz = hire("Luz", "EMPLOYEE");
        long norte = body(call(post("/api/branches"), owner, "{\"name\":\"Norte\"}").andExpect(status().isCreated())).get("id").asLong();
        long ownerId = -1;
        for (JsonNode e : body(call(get("/api/employees"), owner, null))) if (e.get("role").asString().equals("OWNER")) ownerId = e.get("id").asLong();
        String to = "{\"branchId\":%d,\"startDate\":\"%s\"}".formatted(norte, today.plusDays(1));
        call(post("/api/employees/" + ownerId + "/transfer"), eva.token(), to).andExpect(status().isForbidden());
        call(post("/api/employees/" + luz.id() + "/transfer"), eva.token(), to).andExpect(status().isOk());
    }

    @Test
    void simultaneousRequestsDoNotDuplicate() throws Exception {
        Person luz = hire("Luz", "EMPLOYEE");
        LocalDate day = today.minusDays(4);
        assertThat(together(6, () -> call(post("/api/overtime"), luz.token(), overtime("", day, "18:00", "20:00"))))
                .containsOnlyOnce(201).containsOnly(201, 409);

        LocalDate month = today.plusMonths(2).withDayOfMonth(1);
        long sched = schedule(month);
        assertThat(together(6, () -> shift(sched, luz.id(), month, "09:00", "17:00"))).containsOnlyOnce(201).containsOnly(201, 409);
        assertThat(together(4, () -> register("doble-" + s + "@test.com", "secreta123"))).containsOnlyOnce(201).containsOnly(201, 409);
    }

    @Test
    void passwordsAreMeasuredInBytes() throws Exception {
        register("larga-" + s + "@test.com", "ñ".repeat(40)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.password").exists());
        register("justa-" + s + "@test.com", "ñ".repeat(36)).andExpect(status().isCreated());
    }

    @Test
    void theManagersNoteDoesNotTravelWithASwap() throws Exception {
        Person luz = hire("Luz", "EMPLOYEE"), beto = hire("Beto", "EMPLOYEE");
        LocalDate month = today.plusMonths(2).withDayOfMonth(1);
        long sched = schedule(month);
        long a = body(shift(sched, luz.id(), month, "09:00", "17:00")).get("id").asLong();
        long b = body(shift(sched, beto.id(), month.plusDays(1), "09:00", "17:00")).get("id").asLong();
        publish(sched);
        long swap = body(call(post("/api/swaps"), luz.token(), "{\"requesterShiftId\":%d,\"targetShiftId\":%d}".formatted(a, b))
                .andExpect(status().isCreated())).get("id").asLong();
        call(post("/api/swaps/" + swap + "/accept"), beto.token(), null).andExpect(status().isOk());
        call(post("/api/swaps/" + swap + "/approve"), owner, null).andExpect(status().isOk());
        String mine = "/api/calendar?from=%s&to=%s&mine=true".formatted(month, month.plusDays(5));
        call(get(mine), beto.token(), null).andExpect(jsonPath("$.shifts[0].id").value(a)).andExpect(jsonPath("$.shifts[0].notes").isEmpty());
    }

    @Test
    void forgottenPasswordIsResetByMail() throws Exception {
        String email = "duena-" + s + "@test.com";
        String ask = "{\"email\":\"%s\"}";
        when(mailer.enabled()).thenReturn(false);
        call(get("/api/auth/config"), null, null).andExpect(jsonPath("$.passwordReset").value(false));
        call(post("/api/auth/password-reset"), null, ask.formatted(email)).andExpect(status().isConflict());

        when(mailer.enabled()).thenReturn(true);
        clearInvocations(mailer);
        // La misma respuesta exista o no la cuenta; repetir enseguida no manda otro correo
        call(post("/api/auth/password-reset"), null, ask.formatted("nadie-" + s + "@test.com")).andExpect(status().isNoContent());
        call(post("/api/auth/password-reset"), null, ask.formatted(email.toUpperCase())).andExpect(status().isNoContent());
        call(post("/api/auth/password-reset"), null, ask.formatted(email)).andExpect(status().isNoContent());
        ArgumentCaptor<Mailer.Mail> sent = ArgumentCaptor.forClass(Mailer.Mail.class);
        verify(mailer, times(1)).sendAsync(sent.capture());
        assertThat(sent.getValue().to()).isEqualTo(email);
        Matcher m = Pattern.compile("/reset/([A-Za-z0-9_-]+)").matcher(sent.getValue().text());
        assertThat(m.find()).isTrue();
        call(post("/api/auth/password-reset/" + m.group(1)), null, "{\"password\":\"nueva-clave-1\"}").andExpect(status().isNoContent());
        call(post("/api/auth/login"), null, "{\"email\":\"%s\",\"password\":\"nueva-clave-1\"}".formatted(email)).andExpect(status().isOk());
    }

    @Test
    void eachPersonEditsTheirOwnAccount() throws Exception {
        Person ana = hire("Cuenta", "EMPLOYEE");
        call(get("/api/account"), null, null).andExpect(status().isUnauthorized());
        call(get("/api/account"), ana.token(), null).andExpect(status().isOk()).andExpect(jsonPath("$.email").value(ana.email()))
                .andExpect(jsonPath("$.phone").isEmpty()).andExpect(jsonPath("$.hasPassword").value(true));
        call(put("/api/account"), ana.token(), "{\"firstName\":\" \",\"lastName\":\"X\",\"phone\":\"abc\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.firstName").exists()).andExpect(jsonPath("$.errors.phone").exists());
        call(put("/api/account"), ana.token(), "{\"firstName\":\"Anita\",\"lastName\":\"Paz\",\"phone\":\"11 5555-1234\"}").andExpect(status().isOk());
        call(get("/api/me"), ana.token(), null).andExpect(jsonPath("$.firstName").value("Anita"));
        call(get("/api/employees/" + ana.id()), owner, null).andExpect(jsonPath("$.phone").value("11 5555-1234")).andExpect(jsonPath("$.lastName").value("Paz"));
        call(get("/api/employees/" + ana.id() + "/history"), owner, null).andExpect(jsonPath("$[0].action").value("EMPLOYEE_UPDATED"));
    }

    @Test
    void changingThePasswordAsksForTheCurrentOneAndClosesOtherSessions() throws Exception {
        Person ana = hire("Clave", "EMPLOYEE");
        String login = "{\"email\":\"" + ana.email() + "\",\"password\":\"%s\",\"remember\":true}";
        String change = "{\"currentPassword\":\"%s\",\"newPassword\":\"%s\"}";
        String token = body(call(post("/api/auth/login"), null, login.formatted(PASSWORD))).get("accessToken").asString();
        // Un error no cierra la sesión (400, no 401)
        call(post("/api/account/password"), token, change.formatted("otra-cosa-1", "nueva-clave-1")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("La contraseña actual no es correcta."));
        call(post("/api/account/password"), token, change.formatted(PASSWORD, "corta")).andExpect(status().isBadRequest());
        call(post("/api/account/password"), token, change.formatted(PASSWORD, PASSWORD)).andExpect(status().isBadRequest());
        call(get("/api/me"), token, null).andExpect(status().isOk());

        Thread.sleep(1100); // las sesiones se comparan a segundos
        JsonNode fresh = body(call(post("/api/account/password"), token, change.formatted(PASSWORD, "nueva-clave-1")).andExpect(status().isOk()));
        assertThat(days(fresh, true)).isEqualTo(30); // conserva «mantener la sesión»
        call(get("/api/me"), fresh.get("accessToken").asString(), null).andExpect(status().isOk());
        call(get("/api/me"), token, null).andExpect(status().isUnauthorized());
        call(get("/api/me"), ana.token(), null).andExpect(status().isUnauthorized());
        call(post("/api/auth/login"), null, login.formatted(PASSWORD)).andExpect(status().isUnauthorized());
        call(post("/api/auth/login"), null, login.formatted("nueva-clave-1")).andExpect(status().isOk());

        // Probar contraseñas desde una sesión abierta también tiene freno
        String now = fresh.get("accessToken").asString();
        for (int i = 0; i < 5; i++) call(post("/api/account/password"), now, change.formatted("mala-" + i, "nueva-clave-2")).andExpect(status().isBadRequest());
        call(post("/api/account/password"), now, change.formatted("nueva-clave-1", "nueva-clave-2")).andExpect(status().isTooManyRequests());
    }

    @Test
    void theOwnerHandsOverTheRoleWithTheirPassword() throws Exception {
        Person mario = hire("Mario", "MANAGER"), otro = hire("Otro", "MANAGER"), ana = hire("Ana", "EMPLOYEE");
        String path = "/api/account/transfer-ownership", request = "{\"membershipId\":%d,\"password\":\"%s\"}";
        // Solo el dueño, con su contraseña y a un encargado activo de su empresa que ya aceptó
        call(post(path), mario.token(), request.formatted(mario.id(), PASSWORD)).andExpect(status().isForbidden());
        call(post(path), owner, request.formatted(mario.id(), "otra-cosa-1")).andExpect(status().isBadRequest());
        call(post(path), owner, request.formatted(ana.id(), "secreta123")).andExpect(status().isConflict());
        call(post(path), owner, request.formatted(999_999_999L, "secreta123")).andExpect(status().isNotFound());
        long invited = body(call(post("/api/employees"), owner, """
            {"firstName":"Sin","lastName":"Aceptar","email":"sin-%s@test.com","role":"MANAGER"}""".formatted(s)).andExpect(status().isCreated()))
                .get("employee").get("id").asLong();
        call(post(path), owner, request.formatted(invited, "secreta123")).andExpect(status().isConflict());
        String mine = body(register("ajena-" + s + "@test.com", "secreta123").andExpect(status().isCreated())).get("accessToken").asString();
        call(post(path), mine, request.formatted(mario.id(), "secreta123")).andExpect(status().isNotFound());
        call(get("/api/me"), owner, null).andExpect(jsonPath("$.role").value("OWNER"));

        // Dos pedidos a la vez: vale uno solo y queda un único dueño
        var targets = new java.util.concurrent.ConcurrentLinkedQueue<>(List.of(mario.id(), otro.id()));
        assertThat(together(2, () -> call(post(path), owner, request.formatted(targets.poll(), "secreta123"))))
                .containsExactlyInAnyOrder(200, 403);
        assertThat(db.queryForObject("""
            select count(*) from memberships where role = 'OWNER'
              and company_id = (select company_id from memberships where id = ?)""", Integer.class, mario.id())).isEqualTo(1);

        boolean won = body(call(get("/api/me"), mario.token(), null)).get("role").asString().equals("OWNER");
        Person boss = won ? mario : otro, manager = won ? otro : mario;
        // La sesión abierta del anterior ya es de encargado; el nuevo administra encargados, incluido el anterior
        JsonNode before = body(call(get("/api/me"), owner, null).andExpect(jsonPath("$.role").value("MANAGER")));
        call(post("/api/employees/" + manager.id() + "/deactivate"), owner, null).andExpect(status().isForbidden());
        call(post("/api/employees/" + manager.id() + "/deactivate"), boss.token(), null).andExpect(status().isOk());
        call(get("/api/employees/" + boss.id() + "/history"), boss.token(), null).andExpect(jsonPath("$[0].action").value("OWNERSHIP_TRANSFERRED"));
        call(get("/api/notifications"), boss.token(), null).andExpect(jsonPath("$[0].type").value("OWNERSHIP_TRANSFERRED"));
        call(get("/api/notifications"), owner, null).andExpect(jsonPath("$[0].type").value("OWNERSHIP_TRANSFERRED"));
        long former = db.queryForObject("select id from memberships where user_id = ?", Long.class, before.get("userId").asLong());
        call(post("/api/employees/" + former + "/deactivate"), boss.token(), null).andExpect(status().isOk());
        call(get("/api/me"), owner, null).andExpect(status().isUnauthorized());
    }

    /** Días hasta que vence y si es de las que se mantienen. */
    private long days(JsonNode session, boolean remembered) throws Exception {
        String[] parts = session.get("accessToken").asString().split("\\.");
        JsonNode claims = json.readTree(new String(java.util.Base64.getUrlDecoder().decode(parts[1]), java.nio.charset.StandardCharsets.UTF_8));
        assertThat(claims.get("rem").asBoolean()).isEqualTo(remembered);
        return (claims.get("exp").asLong() - claims.get("iat").asLong()) / 86_400;
    }

    @Test
    void keepingTheSessionIsOptionalRenewsWithUseAndStillCloses() throws Exception {
        Person ana = hire("Mantiene", "EMPLOYEE");
        String login = "{\"email\":\"" + ana.email() + "\",\"password\":\"" + PASSWORD + "\"%s}";

        // Sin pedirlo, la sesión es corta y no se renueva
        JsonNode brief = body(call(post("/api/auth/login"), null, login.formatted("")).andExpect(status().isOk()));
        assertThat(days(brief, false)).isZero();
        call(post("/api/auth/refresh"), brief.get("accessToken").asString(), null).andExpect(status().isForbidden());

        JsonNode kept = body(call(post("/api/auth/login"), null, login.formatted(",\"remember\":true")).andExpect(status().isOk()));
        assertThat(days(kept, true)).isEqualTo(30);
        String token = kept.get("accessToken").asString();
        JsonNode renewed = body(call(post("/api/auth/refresh"), token, null).andExpect(status().isOk()));
        assertThat(days(renewed, true)).isEqualTo(30);
        // Cambiar de empresa conserva la elección
        JsonNode switched = body(call(post("/api/auth/switch-company/" + kept.get("me").get("companyId").asLong()), token, null).andExpect(status().isOk()));
        assertThat(days(switched, true)).isEqualTo(30);
        call(post("/api/auth/refresh"), null, null).andExpect(status().isUnauthorized());

        // Restablecer la contraseña o dar de baja la cierra igual, y no se puede renovar
        db.update("update users set sessions_valid_from = now() + interval '1 minute' where email = ?", ana.email());
        call(post("/api/auth/refresh"), token, null).andExpect(status().isUnauthorized());
        db.update("update users set sessions_valid_from = null where email = ?", ana.email());
        call(get("/api/me"), token, null).andExpect(status().isOk());
        call(post("/api/employees/" + ana.id() + "/deactivate"), owner, null).andExpect(status().is2xxSuccessful());
        call(post("/api/auth/refresh"), token, null).andExpect(status().isUnauthorized());
    }

    /** La tendencia se suma en la base: tiene que dar lo mismo que el detalle (redondeo por turno, pausa, abiertos). */
    @Test
    void theTrendAddsUpToTheSameHoursAsTheDetail() throws Exception {
        Person ana = hire("Ana", "EMPLOYEE"), leo = hire("Leo", "EMPLOYEE");
        LocalDate month = today.minusMonths(1).withDayOfMonth(1);
        long sched = schedule(month);
        shift(sched, ana.id(), month, "09:00", "13:20").andExpect(status().isCreated());
        long second = body(shift(sched, ana.id(), month.plusDays(1), "22:10", "06:03").andExpect(status().isCreated())).get("id").asLong();
        call(post("/api/schedules/" + sched + "/shifts"), owner, """
            {"membershipId":%d,"workDate":"%s","startTime":"09:00","breakStart":"12:50","breakEnd":"16:15","endTime":"20:00"}"""
                .formatted(leo.id(), month.plusDays(2))).andExpect(status().isCreated());
        shift(sched, leo.id(), month.plusDays(3), "10:00", "18:00").andExpect(status().isCreated());
        String stats = "?year=" + month.getYear() + "&month=" + month.getMonthValue();
        // En borrador no cuenta
        assertThat(body(call(get("/api/statistics/company" + stats), owner, null)).get("trend").get(5).get("scheduledHours").asDouble()).isZero();
        publish(sched);
        call(post("/api/work-records/confirm"), owner, "{\"shiftIds\":[%d]}".formatted(second)).andExpect(jsonPath("$.created").value(1));

        JsonNode all = body(call(get("/api/statistics/company" + stats), owner, null));
        // 4,3 + 7,9 + 7,6 (3 h 50 + 3 h 45) + 8
        assertThat(all.get("totals").get("scheduledHours").asDouble()).isEqualTo(27.8);
        for (JsonNode stat : List.of(all, body(call(get("/api/statistics/company" + stats + "&branchId=" + branch), owner, null)),
                body(call(get("/api/statistics/me" + stats), ana.token(), null)))) {
            JsonNode sum = stat.has("totals") ? stat.get("totals") : stat.get("summary"), last = stat.get("trend").get(5);
            assertThat(stat.get("trend").size()).isEqualTo(6);
            assertThat(last.get("scheduledHours").asDouble()).isEqualTo(sum.get("scheduledHours").asDouble()).isPositive();
            assertThat(last.get("workedHours").asDouble()).isEqualTo(sum.get("workedHours").asDouble()).isEqualTo(7.9);
        }
    }

    @Test
    void theTeamCalendarOpensOnTheOwnBranch() throws Exception {
        Person luz = hire("Luz", "EMPLOYEE"); // con una sola sucursal, queda en ella
        long centro = body(call(post("/api/branches"), owner, "{\"name\":\"Centro\"}")).get("id").asLong();
        JsonNode mine = body(call(get("/api/employees/" + luz.id()), owner, null));
        String range = "/api/calendar?ownBranch=true&from=" + today + "&to=" + today.plusDays(6);
        call(get(range), luz.token(), null).andExpect(status().isOk()).andExpect(jsonPath("$.branches.length()").value(1))
                .andExpect(jsonPath("$.branchId").value(mine.get("branchId").asLong()));
        // El dueño abre en la suya y puede pedir otra. El empleado, no.
        call(get(range), owner, null).andExpect(jsonPath("$.branches.length()").value(2)).andExpect(jsonPath("$.branchId").value(branch));
        call(get(range + "&branchId=" + centro), owner, null).andExpect(jsonPath("$.branchId").value(centro));
        call(get(range + "&branchId=" + centro), luz.token(), null).andExpect(status().isForbidden());
        // Historial de la sucursal, de a tandas y lo último primero
        call(get("/api/schedules/branch-history?branchId=" + centro + "&limit=1"), owner, null).andExpect(jsonPath("$.length()").value(1));
    }
}
