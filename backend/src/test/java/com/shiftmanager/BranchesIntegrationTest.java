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

/** Sucursales: personal por sucursal, franqueros, traslados, copia entre sucursales, estadísticas y exportación. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
class BranchesIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired JsonMapper json;

    String mgr;
    long main, centro;                 // sucursales
    long mgrMember, ana, beto, floater; // ana: principal, beto: centro, floater: franquero (base principal)
    String anaToken, betoToken;
    long morning, afternoon, dayOff;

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

    private JsonNode hire(String first, Long branchId, boolean isFloater) throws Exception {
        return body(call(post("/api/employees"), mgr, """
            {"firstName":"%s","lastName":"Test","email":"%s","branchId":%s,"work":{"weeklyHours":40,"floater":%s}}"""
                .formatted(first, email(first.toLowerCase()), branchId, isFloater)).andExpect(status().isCreated()));
    }

    private String accept(JsonNode created) throws Exception {
        String url = created.get("invitation").get("inviteUrl").asString();
        return body(call(post("/api/invitations/" + url.substring(url.lastIndexOf('/') + 1) + "/accept"), null,
                "{\"password\":\"empleado123\"}")).get("accessToken").asString();
    }

    private long schedule(long branchId, int year, int month) throws Exception {
        return body(call(post("/api/schedules"), mgr, "{\"branchId\":%d,\"year\":%d,\"month\":%d}".formatted(branchId, year, month))
                .andExpect(status().isCreated())).get("schedule").get("id").asLong();
    }

    private ResultActions shift(long scheduleId, Long member, String date, long type) throws Exception {
        return call(post("/api/schedules/" + scheduleId + "/shifts"), mgr,
                "{\"membershipId\":%s,\"workDate\":\"%s\",\"shiftTypeId\":%d}".formatted(member, date, type));
    }

    private List<Long> planned(long scheduleId) throws Exception {
        List<Long> ids = new ArrayList<>();
        body(call(get("/api/schedules/" + scheduleId), mgr, null)).get("employees").forEach(e -> ids.add(e.get("membershipId").asLong()));
        return ids;
    }

    private List<String> codes(JsonNode issues) {
        List<String> out = new ArrayList<>();
        issues.forEach(i -> out.add(i.get("code").asString()));
        return out;
    }

    @BeforeEach
    void setUp() throws Exception {
        mgr = body(call(post("/api/auth/register"), null, """
            {"companyName":"Panadería","timeZone":"America/Argentina/Buenos_Aires","firstName":"Eva","lastName":"Encargada",
             "email":"%s","password":"secreta123"}""".formatted(email("mgr")))).get("accessToken").asString();
        JsonNode branches = body(call(get("/api/branches"), mgr, null));
        assertThat(branches.size()).isEqualTo(1);
        main = branches.get(0).get("id").asLong();
        centro = body(call(post("/api/branches"), mgr, "{\"name\":\"Centro\",\"address\":\"Av. 1\"}")
                .andExpect(status().isCreated())).get("id").asLong();
        for (JsonNode e : body(call(get("/api/employees"), mgr, null))) {
            if (e.get("role").asString().equals("OWNER")) mgrMember = e.get("id").asLong();
        }

        JsonNode a = hire("Ana", main, false), b = hire("Beto", centro, false);
        ana = a.get("employee").get("id").asLong();
        beto = b.get("employee").get("id").asLong();
        anaToken = accept(a);
        betoToken = accept(b);
        floater = hire("Fran", main, true).get("employee").get("id").asLong();
        morning = typeId("Mañana");
        afternoon = typeId("Tarde");
        dayOff = typeId("Franco");
    }

    @Test
    void companyStartsWithMainBranchAndBranchesAreManaged() throws Exception {
        call(get("/api/branches"), mgr, null)
                .andExpect(jsonPath("$[?(@.name=='Sucursal principal')].employees").value(3))
                .andExpect(jsonPath("$[?(@.name=='Centro')].employees").value(1));
        call(get("/api/employees/" + beto), mgr, null)
                .andExpect(jsonPath("$.branchName").value("Centro"))
                .andExpect(jsonPath("$.floater").value(false));
        call(get("/api/employees/" + floater), mgr, null).andExpect(jsonPath("$.floater").value(true))
                .andExpect(jsonPath("$.staffType").value("FLOATER"));
        // Tipos de empleado: refuerzo y vendedor a prueba también rotan entre sucursales
        long refuerzo = body(call(post("/api/employees"), mgr, """
            {"firstName":"Rita","lastName":"Refuerzo","email":"%s","branchId":%d,"work":{"staffType":"REINFORCEMENT"}}"""
                .formatted(email("rita"), main)).andExpect(status().isCreated())).get("employee").get("id").asLong();
        call(get("/api/employees/" + refuerzo), mgr, null).andExpect(jsonPath("$.staffType").value("REINFORCEMENT"))
                .andExpect(jsonPath("$.floater").value(false));
        long sCentro = schedule(centro, 2027, 6);
        JsonNode cand = body(call(get("/api/schedules/" + sCentro), mgr, null)).get("candidates");
        assertThat(cand.findValuesAsString("staffType")).containsExactlyInAnyOrder("FLOATER", "REINFORCEMENT");
        // Con un turno pasa a ser fila (una sola por persona) y deja de ser candidato
        shift(sCentro, refuerzo, "2027-06-02", morning).andExpect(status().isCreated());
        shift(sCentro, refuerzo, "2027-06-03", morning).andExpect(status().isCreated());
        JsonNode d = body(call(get("/api/schedules/" + sCentro), mgr, null));
        assertThat(planned(sCentro).stream().filter(x -> x == refuerzo).count()).isEqualTo(1);
        assertThat(d.get("candidates").findValuesAsString("staffType")).containsExactly("FLOATER");
        // Cambiar el tipo queda auditado; un valor inválido se rechaza
        call(put("/api/employees/" + refuerzo), mgr, """
            {"firstName":"Rita","lastName":"Refuerzo","role":"EMPLOYEE","work":{"staffType":"TRIAL"}}""").andExpect(status().isOk())
                .andExpect(jsonPath("$.staffType").value("TRIAL"));
        call(put("/api/employees/" + refuerzo), mgr, """
            {"firstName":"Rita","lastName":"Refuerzo","role":"EMPLOYEE","work":{"staffType":"JEFE"}}""").andExpect(status().isBadRequest());

        call(post("/api/branches"), mgr, "{\"name\":\"centro\"}").andExpect(status().isConflict());
        call(post("/api/branches"), anaToken, "{\"name\":\"Norte\"}").andExpect(status().isForbidden());
        call(post("/api/branches"), mgr, "{\"name\":\"\"}").andExpect(status().isBadRequest());
        // Con personal no se puede desactivar
        call(post("/api/branches/" + centro + "/deactivate"), mgr, null).andExpect(status().isConflict());
        long norte = body(call(post("/api/branches"), mgr, "{\"name\":\"Norte\"}")).get("id").asLong();
        call(post("/api/branches/" + norte + "/deactivate"), mgr, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));
        call(post("/api/employees"), mgr, """
            {"firstName":"X","lastName":"Y","email":"%s","branchId":%d}""".formatted(email("x"), norte))
                .andExpect(status().isConflict());
        call(get("/api/schedules/branch-history?branchId=" + norte), mgr, null)
                .andExpect(jsonPath("$[0].action").value("BRANCH_DEACTIVATED"));
    }

    @Test
    void schedulesBelongToABranchAndPlanItsStaffPlusFloaters() throws Exception {
        // Con más de una sucursal hay que indicarla
        call(post("/api/schedules"), mgr, "{\"year\":2027,\"month\":3}").andExpect(status().isBadRequest());
        long sMain = schedule(main, 2027, 3), sCentro = schedule(centro, 2027, 3);
        call(post("/api/schedules"), mgr, "{\"branchId\":%d,\"year\":2027,\"month\":3}".formatted(centro)).andExpect(status().isConflict());

        // los encargados no tienen horario
        assertThat(planned(sMain)).contains(ana, floater).doesNotContain(beto, mgrMember);
        // El personal que rota (franquero de la principal) no ocupa fila en Centro hasta que se le asigna un turno:
        // se ofrece como candidato con su tipo
        assertThat(planned(sCentro)).contains(beto).doesNotContain(ana, mgrMember, floater);
        JsonNode cand = body(call(get("/api/schedules/" + sCentro), mgr, null)).get("candidates");
        assertThat(cand.size()).isEqualTo(1);
        assertThat(cand.get(0).get("membershipId").asLong()).isEqualTo(floater);
        assertThat(cand.get(0).get("staffType").asString()).isEqualTo("FLOATER");
        call(get("/api/schedules?branchId=" + centro), mgr, null).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].branchName").value("Centro"));

        // El franquero cubre el franco de Beto en Centro; no puede estar a la vez en la principal
        shift(sCentro, beto, "2027-03-02", dayOff).andExpect(status().isCreated());
        shift(sCentro, floater, "2027-03-02", morning).andExpect(status().isCreated());
        shift(sMain, floater, "2027-03-02", morning).andExpect(status().isConflict());
        shift(sMain, floater, "2027-03-03", morning).andExpect(status().isCreated());
        call(get("/api/schedules/" + sMain), mgr, null)
                .andExpect(jsonPath("$.elsewhere[0].branchName").value("Centro"))
                .andExpect(jsonPath("$.elsewhere[0].workDate").value("2027-03-02"));

        // Al publicar Centro se avisa a su personal (y al franquero), no a Ana
        call(post("/api/schedules/" + sCentro + "/publish"), mgr, "{}").andExpect(status().isOk());
        assertThat(body(call(get("/api/notifications/unread-count"), betoToken, null)).get("count").asInt()).isEqualTo(1);
        assertThat(body(call(get("/api/notifications/unread-count"), anaToken, null)).get("count").asInt()).isZero();
    }

    @Test
    void employeesOnlySeeSchedulesOfBranchesWhereTheyWork() throws Exception {
        long sMain = schedule(main, 2027, 4), sCentro = schedule(centro, 2027, 4);
        shift(sMain, ana, "2027-04-05", morning).andExpect(status().isCreated());
        shift(sCentro, beto, "2027-04-05", morning).andExpect(status().isCreated());
        call(post("/api/schedules/" + sMain + "/publish"), mgr, "{}").andExpect(status().isOk());
        call(post("/api/schedules/" + sCentro + "/publish"), mgr, "{}").andExpect(status().isOk());
        String april = "/api/calendar?from=2027-04-01&to=2027-04-30";

        // Ana (principal) no ve Centro: ni en la lista de sucursales, ni sus turnos, ni pidiéndola directamente
        JsonNode view = body(call(get(april), anaToken, null).andExpect(status().isOk()));
        assertThat(view.findValuesAsString("branchName")).doesNotContain("Centro");
        assertThat(view.get("branches").size()).isEqualTo(1);
        assertThat(view.get("shifts").size()).isEqualTo(1);
        call(get(april + "&branchId=" + centro), anaToken, null).andExpect(status().isForbidden());
        call(get(april + "&membershipId=" + beto), anaToken, null).andExpect(jsonPath("$.shifts.length()").value(0));

        // Si le asignan un turno en Centro, esa planilla pasa a estar disponible para ese período
        shift(sCentro, ana, "2027-04-06", afternoon).andExpect(status().isCreated());
        call(get(april + "&branchId=" + centro), anaToken, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.shifts.length()").value(2))
                .andExpect(jsonPath("$.branches.length()").value(2));
        call(get("/api/calendar?from=2027-05-01&to=2027-05-31&branchId=" + centro), anaToken, null).andExpect(status().isForbidden());

        // El encargado ve todo
        call(get(april + "&branchId=" + centro), mgr, null).andExpect(status().isOk());
    }

    @Test
    void transfersRotateStaffBetweenBranchesKeepingHistory() throws Exception {
        long janMain = schedule(main, 2027, 1), febMain = schedule(main, 2027, 2), febCentro = schedule(centro, 2027, 2);
        call(post("/api/employees/" + ana + "/transfer"), mgr, "{\"branchId\":%d,\"startDate\":\"2027-02-01\"}".formatted(centro))
                .andExpect(status().isOk()).andExpect(jsonPath("$.branchName").value("Centro"));
        call(post("/api/employees/" + ana + "/transfer"), mgr, "{\"branchId\":%d,\"startDate\":\"2027-03-01\"}".formatted(centro))
                .andExpect(status().isConflict());
        call(post("/api/employees/" + ana + "/transfer"), mgr, "{\"branchId\":%d,\"startDate\":\"2027-01-15\"}".formatted(main))
                .andExpect(status().isBadRequest());

        assertThat(planned(janMain)).contains(ana);
        assertThat(planned(febMain)).doesNotContain(ana);
        assertThat(planned(febCentro)).contains(ana);

        call(get("/api/employees/" + ana + "/branches"), mgr, null)
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].branchName").value("Centro"))
                .andExpect(jsonPath("$[1].endDate").value("2027-01-31"));
        call(get("/api/schedules/branch-history?branchId=" + centro), mgr, null)
                .andExpect(jsonPath("$[?(@.action=='EMPLOYEE_TRANSFERRED_IN')]").exists());
        call(get("/api/employees/" + ana + "/history"), mgr, null)
                .andExpect(jsonPath("$[?(@.action=='EMPLOYEE_TRANSFERRED')]").exists());
    }

    /** Un traslado con la fecha mal puesta se cancela mientras no empezó; la sucursal no se desactiva con gente todavía adentro. */
    @Test
    void scheduledTransferCanBeCancelled() throws Exception {
        var today = java.time.LocalDate.now(java.time.ZoneId.of("America/Argentina/Buenos_Aires"));
        String path = "/api/employees/" + beto + "/transfer", body = "{\"branchId\":%d,\"startDate\":\"%s\"}";
        call(delete(path), mgr, null).andExpect(status().isConflict()); // nada para cancelar
        call(post(path), mgr, body.formatted(main, "2099-01-01")).andExpect(status().isBadRequest());
        call(post(path), mgr, body.formatted(main, today.plusDays(40))).andExpect(status().isOk());
        call(post("/api/branches/" + centro + "/deactivate"), mgr, null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("programado")));
        call(post(path), mgr, body.formatted(centro, today.plusDays(1))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("cancelalo")));

        call(delete(path), anaToken, null).andExpect(status().isForbidden());
        call(delete(path), mgr, null).andExpect(status().isOk()).andExpect(jsonPath("$.branchName").value("Centro"));
        call(get("/api/employees/" + beto + "/branches"), mgr, null).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].endDate").doesNotExist());
        call(get("/api/employees/" + beto + "/history"), mgr, null).andExpect(jsonPath("$[?(@.action=='TRANSFER_CANCELLED')]").exists());
        call(post(path), mgr, body.formatted(main, today.plusDays(1))).andExpect(status().isOk());
    }

    /** Un intercambio no sirve para ver horarios de una sucursal cuya planilla no se puede ver. */
    @Test
    void swapsOnlyWithBranchesTheEmployeeCanSee() throws Exception {
        long sMain = schedule(main, 2027, 4), sCentro = schedule(centro, 2027, 4);
        long mine = body(shift(sMain, ana, "2027-04-05", morning)).get("id").asLong();
        long theirs = body(shift(sCentro, beto, "2027-04-06", morning)).get("id").asLong();
        call(post("/api/schedules/" + sMain + "/publish"), mgr, "{}").andExpect(status().isOk());
        call(post("/api/schedules/" + sCentro + "/publish"), mgr, "{}").andExpect(status().isOk());
        String swap = "{\"requesterShiftId\":%d,\"targetShiftId\":%d}".formatted(mine, theirs);
        call(post("/api/swaps"), anaToken, swap).andExpect(status().isForbidden());
        // Con un turno propio en Centro esa planilla se ve, y se puede pedir
        shift(sCentro, ana, "2027-04-20", morning).andExpect(status().isCreated());
        call(post("/api/swaps"), anaToken, swap).andExpect(status().isCreated());
    }

    @Test
    void copyingFromAnotherBranchCreatesVacantShifts() throws Exception {
        long sMain = schedule(main, 2027, 4), sCentro = schedule(centro, 2027, 4);
        call(post("/api/schedules/" + sMain + "/shifts"), mgr, "{\"membershipId\":%d,\"workDate\":\"2027-04-05\",\"shiftTypeId\":%d,\"notes\":\"Privada\"}"
                .formatted(ana, morning)).andExpect(status().isCreated());
        shift(sMain, floater, "2027-04-05", afternoon).andExpect(status().isCreated());
        // a un encargado no se le asignan turnos
        shift(sMain, mgrMember, "2027-04-05", afternoon).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("encargados no tienen horario")));
        shift(sMain, ana, "2027-04-06", dayOff).andExpect(status().isCreated());

        JsonNode r = body(call(post("/api/schedules/" + sCentro + "/copy"), mgr,
                "{\"sourceFrom\":\"2027-04-05\",\"sourceTo\":\"2027-04-11\",\"targetFrom\":\"2027-04-12\",\"sourceBranchId\":%d}".formatted(main))
                .andExpect(status().isOk()));
        assertThat(r.get("created").asInt()).isEqualTo(2); // el franco no se copia

        JsonNode detail = body(call(get("/api/schedules/" + sCentro), mgr, null));
        assertThat(detail.get("shifts").size()).isEqualTo(2);
        detail.get("shifts").forEach(s -> assertThat(s.get("membershipId").isNull() && s.get("notes").isNull()).isTrue());
        assertThat(codes(body(call(get("/api/schedules/" + sCentro + "/issues"), mgr, null)))).contains("VACANT_SHIFT");

        // Asignar la vacante a Beto
        long vacantId = detail.get("shifts").get(0).get("id").asLong();
        call(put("/api/schedules/" + sCentro + "/shifts/" + vacantId), mgr,
                "{\"membershipId\":%d,\"workDate\":\"2027-04-12\",\"shiftTypeId\":%d}".formatted(beto, morning))
                .andExpect(status().isOk()).andExpect(jsonPath("$.employeeName").value("Beto Test"));
        // Una vacante no puede ser franco
        call(post("/api/schedules/" + sCentro + "/shifts"), mgr, "{\"workDate\":\"2027-04-20\",\"dayOff\":true}")
                .andExpect(status().isBadRequest());
    }

    @Test
    void statsAndExcelExport() throws Exception {
        long s = schedule(main, 2027, 5);
        shift(s, ana, "2027-05-03", morning).andExpect(status().isCreated());
        shift(s, ana, "2027-05-04", morning).andExpect(status().isCreated());
        shift(s, ana, "2027-05-05", dayOff).andExpect(status().isCreated());
        call(post("/api/schedules/" + s + "/shifts"), mgr, "{\"workDate\":\"2027-05-08\",\"shiftTypeId\":%d}".formatted(morning))
                .andExpect(status().isCreated());

        call(get("/api/schedules/" + s + "/stats"), mgr, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totals.hours").value(16.0))
                .andExpect(jsonPath("$.totals.shifts").value(2))
                .andExpect(jsonPath("$.totals.dayOffs").value(1))
                .andExpect(jsonPath("$.totals.vacantShifts").value(1))
                .andExpect(jsonPath("$.totals.uncoveredDays").value(29))
                .andExpect(jsonPath("$.employees[0].name").value("Ana Test"))
                .andExpect(jsonPath("$.days[2].people").value(1));
        call(get("/api/schedules/" + s + "/stats"), anaToken, null).andExpect(status().isForbidden());

        var res = call(get("/api/schedules/" + s + "/export"), mgr, null).andExpect(status().isOk())
                .andReturn().getResponse();
        assertThat(res.getHeader("Content-Disposition")).contains("horario-sucursal-principal-2027-05.xlsx");
        byte[] bytes = res.getContentAsByteArray();
        assertThat(bytes.length).isGreaterThan(1000);
        assertThat(new String(bytes, 0, 2)).isEqualTo("PK"); // zip (xlsx)
        try (var wb = new org.apache.poi.xssf.usermodel.XSSFWorkbook(new java.io.ByteArrayInputStream(bytes))) {
            var grid = wb.getSheet("Grilla");
            assertThat(wb.getSheet("Turnos").getLastRowNum()).isEqualTo(2 + 4); // título, encabezado y 4 turnos
            assertThat(grid.getRow(0).getCell(0).getStringCellValue()).startsWith("Sucursal principal — Mayo 2027");
            boolean found = false;
            for (var row : grid) {
                if (row.getCell(0) != null && row.getCell(0).getStringCellValue().equals("Test, Ana")) {
                    assertThat(row.getCell(3).getStringCellValue()).isEqualTo("06:00-14:00");
                    assertThat(row.getCell(5).getStringCellValue()).isEqualTo("Franco");
                    found = true;
                }
            }
            assertThat(found).isTrue();
        }
        // La planilla completa es solo del encargado
        call(get("/api/schedules/" + s + "/export"), anaToken, null).andExpect(status().isForbidden());
    }

    @Test
    void branchesAreIsolatedBetweenCompanies() throws Exception {
        String other = body(call(post("/api/auth/register"), null, """
            {"companyName":"Otra","timeZone":"UTC","firstName":"O","lastName":"T","email":"%s","password":"secreta123"}"""
                .formatted(email("other")))).get("accessToken").asString();
        call(get("/api/branches/" + centro), other, null).andExpect(status().isNotFound());
        call(post("/api/schedules"), other, "{\"branchId\":%d,\"year\":2027,\"month\":6}".formatted(centro)).andExpect(status().isNotFound());
        call(post("/api/employees/" + ana + "/transfer"), other, "{\"branchId\":%d,\"startDate\":\"2027-06-01\"}".formatted(centro))
                .andExpect(status().isNotFound());
        call(get("/api/schedules/branch-history?branchId=" + centro), other, null).andExpect(status().isNotFound());
    }
}
