package com.shiftmanager;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;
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

import java.io.ByteArrayInputStream;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Fase 5: RF-07 horas extras y RF-08 estadísticas (horas programadas, registradas y extras). */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
class Phase5StatisticsIntegrationTest {
    static final ZoneId ZONE = ZoneId.of("America/Argentina/Buenos_Aires");

    @Autowired MockMvc mvc;
    @Autowired JsonMapper json;

    String mgr, ana, beto;
    long anaId, betoId, morning, afternoon, dayOff, schedule;
    YearMonth prev = YearMonth.now(ZONE).minusMonths(1);
    long anaDay3, anaDay4, anaDay5, betoDay3;

    private static String email(String p) {
        return p + "-" + UUID.randomUUID().toString().substring(0, 8) + "@test.com";
    }

    private String d(int day) {
        return prev.atDay(day).toString();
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

    private String register() throws Exception {
        return body(call(post("/api/auth/register"), null, """
            {"companyName":"Kiosco","timeZone":"America/Argentina/Buenos_Aires","firstName":"Eva","lastName":"Encargada",
             "email":"%s","password":"secreta123"}""".formatted(email("mgr")))).get("accessToken").asString();
    }

    private String[] hire(String first, String weekly) throws Exception {
        JsonNode c = body(call(post("/api/employees"), mgr, """
            {"firstName":"%s","lastName":"Test","email":"%s","work":{"weeklyHours":%s}}""".formatted(first, email(first.toLowerCase()), weekly)));
        String url = c.get("invitation").get("inviteUrl").asString();
        String token = body(call(post("/api/invitations/" + url.substring(url.lastIndexOf('/') + 1) + "/accept"), null,
                "{\"password\":\"empleado123\"}")).get("accessToken").asString();
        return new String[]{token, c.get("employee").get("id").asString()};
    }

    private long shift(long member, String date, long type) throws Exception {
        return body(call(post("/api/schedules/" + schedule + "/shifts"), mgr,
                "{\"membershipId\":%d,\"workDate\":\"%s\",\"shiftTypeId\":%d}".formatted(member, date, type))
                .andExpect(status().isCreated())).get("id").asLong();
    }

    private ResultActions overtime(String token, String path, Long member, String date, String from, String to, String reason) throws Exception {
        return call(post("/api/overtime" + path), token, "{%s\"workDate\":\"%s\",\"startTime\":\"%s\",\"endTime\":\"%s\",\"reason\":\"%s\"}"
                .formatted(member == null ? "" : "\"membershipId\":" + member + ",", date, from, to, reason));
    }

    private List<String> types(String token) throws Exception {
        List<String> out = new ArrayList<>();
        body(call(get("/api/notifications"), token, null)).forEach(n -> out.add(n.get("type").asString()));
        return out;
    }

    @BeforeEach
    void setUp() throws Exception {
        mgr = register();
        String[] a = hire("Ana", "40"), b = hire("Beto", "null");
        ana = a[0]; anaId = Long.parseLong(a[1]);
        beto = b[0]; betoId = Long.parseLong(b[1]);
        morning = typeId("Mañana");
        afternoon = typeId("Tarde");
        dayOff = typeId("Franco");
        schedule = body(call(post("/api/schedules"), mgr, "{\"year\":%d,\"month\":%d}".formatted(prev.getYear(), prev.getMonthValue())))
                .get("schedule").get("id").asLong();
        anaDay3 = shift(anaId, d(3), morning);   // 06-14
        anaDay4 = shift(anaId, d(4), morning);
        anaDay5 = shift(anaId, d(5), dayOff);
        betoDay3 = shift(betoId, d(3), afternoon); // 14-22
        call(post("/api/schedules/" + schedule + "/publish"), mgr, "{}").andExpect(status().isOk());
    }

    // ------------------------------------------------------------------ RF-07

    @Test
    void overtimeRequestsAreReviewedByManagers() throws Exception {
        long id = body(overtime(ana, "", null, d(4), "15:00", "18:00", "Inventario").andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.hours").value(3.0))
                .andExpect(jsonPath("$.branchName").value("Sucursal principal"))
                .andExpect(jsonPath("$.canCancel").value(true))
                .andExpect(jsonPath("$.canReview").value(false))).get("id").asLong();
        assertThat(types(mgr)).contains("OVERTIME_REQUESTED");

        overtime(ana, "", null, d(4), "10:00", "12:00", "").andExpect(status().isConflict());   // se superpone con su turno
        overtime(ana, "", null, d(4), "17:00", "19:00", "").andExpect(status().isConflict());   // con otra hora extra
        overtime(ana, "", null, LocalDate.now(ZONE).minusDays(200).toString(), "15:00", "18:00", "").andExpect(status().isBadRequest());
        overtime(ana, "", null, d(6), "08:00", "02:00", "").andExpect(status().isBadRequest()); // 18 h
        overtime(ana, "/entries", anaId, d(6), "10:00", "12:00", "").andExpect(status().isForbidden());
        call(get("/api/overtime"), ana, null).andExpect(status().isForbidden());
        call(post("/api/overtime/" + id + "/cancel"), beto, null).andExpect(status().isNotFound());
        call(post("/api/overtime/" + id + "/approve"), ana, null).andExpect(status().isForbidden());

        call(get("/api/overtime?status=PENDING"), mgr, null).andExpect(jsonPath("$[0].canReview").value(true));
        call(post("/api/overtime/" + id + "/approve"), mgr, "{\"comment\":\"Ok\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.reviewedByName").value("Eva Encargada"))
                .andExpect(jsonPath("$.reviewComment").value("Ok"));
        assertThat(types(ana)).contains("OVERTIME_APPROVED");
        call(post("/api/overtime/" + id + "/approve"), mgr, null).andExpect(status().isConflict());
        call(post("/api/overtime/" + id + "/cancel"), ana, null).andExpect(status().isConflict()); // aprobada: solo el encargado

        long second = body(overtime(ana, "", null, d(3), "20:00", "22:00", "")).get("id").asLong();
        call(post("/api/overtime/" + second + "/cancel"), ana, null).andExpect(jsonPath("$.status").value("CANCELLED"));

        long rejected = body(overtime(beto, "", null, d(4), "10:00", "12:00", "")).get("id").asLong();
        call(post("/api/overtime/" + rejected + "/reject"), mgr, "{\"comment\":\"No corresponde\"}")
                .andExpect(jsonPath("$.status").value("REJECTED"));
        assertThat(types(beto)).contains("OVERTIME_REJECTED");

        // Carga directa del encargado: nocturna, queda aprobada
        overtime(mgr, "/entries", betoId, d(3), "22:00", "01:00", "Cierre").andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.source").value("MANAGER_ENTRY"))
                .andExpect(jsonPath("$.overnight").value(true))
                .andExpect(jsonPath("$.hours").value(3.0));
        assertThat(types(beto)).contains("OVERTIME_RECORDED");

        // Al revés tampoco se pisan: ni un turno nuevo ni estirar el que ya estaba sobre horas extras aprobadas
        String put = "{\"membershipId\":%d,\"workDate\":\"%s\",\"startTime\":\"%s\",\"endTime\":\"%s\",\"notes\":\"%s\"}";
        call(put("/api/schedules/" + schedule + "/shifts/" + betoDay3), mgr, put.formatted(betoId, d(3), "14:00", "23:00", ""))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("horas extras aprobadas")));
        call(put("/api/schedules/" + schedule + "/shifts/" + betoDay3), mgr, put.formatted(betoId, d(3), "14:00", "22:00", "Trae llaves"))
                .andExpect(status().isOk());
        // Un día de ausencia confirmada no admite horas extras
        call(post("/api/absences"), mgr, "{\"membershipId\":%d,\"kind\":\"SICK\",\"startsOn\":\"%s\",\"endsOn\":\"%s\"}".formatted(betoId, d(7), d(7)))
                .andExpect(status().isCreated());
        overtime(mgr, "/entries", betoId, d(7), "10:00", "12:00", "").andExpect(status().isConflict());

        call(get("/api/overtime/mine"), ana, null).andExpect(jsonPath("$.length()").value(2));
        call(get("/api/overtime?status=PENDING"), mgr, null).andExpect(jsonPath("$.length()").value(0));
        call(get("/api/overtime?membershipId=" + betoId), mgr, null).andExpect(jsonPath("$.length()").value(2));
    }

    // ------------------------------------------------------------------ RF-08

    @Test
    void workRecordsAndStatisticsSeparateScheduledFromRecordedHours() throws Exception {
        String range = "?from=" + prev.atDay(1) + "&to=" + prev.atEndOfMonth();
        call(get("/api/work-records" + range), mgr, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.rows.length()").value(3))
                .andExpect(jsonPath("$.totals.pending").value(3))
                .andExpect(jsonPath("$.totals.scheduledHours").value(24.0));

        call(post("/api/work-records/confirm"), mgr, "{\"shiftIds\":[%d,%d,%d]}".formatted(anaDay3, betoDay3, anaDay5))
                .andExpect(jsonPath("$.created").value(2)).andExpect(jsonPath("$.skipped").value(1));
        call(post("/api/work-records"), mgr, "{\"shiftId\":%d,\"startTime\":\"06:00\",\"endTime\":\"12:00\"}".formatted(anaDay4))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.hours").value(6.0));
        call(post("/api/work-records"), mgr, "{\"shiftId\":%d}".formatted(anaDay4)).andExpect(status().isConflict());
        call(post("/api/work-records"), mgr, "{\"shiftId\":%d}".formatted(anaDay5)).andExpect(status().isConflict()); // franco
        long loose = body(call(post("/api/work-records"), mgr,
                "{\"membershipId\":%d,\"workDate\":\"%s\",\"startTime\":\"10:00\",\"endTime\":\"12:00\",\"notes\":\"Reemplazo\"}".formatted(anaId, d(6)))
                .andExpect(status().isCreated())).get("id").asLong();
        call(post("/api/work-records"), mgr, "{\"membershipId\":%d,\"workDate\":\"%s\",\"startTime\":\"10:00\",\"endTime\":\"12:00\"}"
                .formatted(anaId, LocalDate.now(ZONE).plusDays(2))).andExpect(status().isBadRequest());
        call(post("/api/work-records"), ana, "{\"shiftId\":%d}".formatted(anaDay4)).andExpect(status().isForbidden());

        JsonNode sheet = body(call(get("/api/work-records" + range), mgr, null));
        assertThat(sheet.get("totals").get("pending").asInt()).isZero();
        assertThat(sheet.get("extra").size()).isEqualTo(1);
        long anaDay3Record = 0;
        for (JsonNode r : sheet.get("rows")) if (r.get("shiftId").asLong() == anaDay3) anaDay3Record = r.get("record").get("id").asLong();
        call(put("/api/work-records/" + anaDay3Record), mgr, "{\"startTime\":\"06:00\",\"endTime\":\"15:00\"}")
                .andExpect(jsonPath("$.hours").value(9.0));
        call(delete("/api/work-records/" + loose), mgr, null).andExpect(status().isNoContent());
        call(get("/api/work-records/mine" + range), ana, null)
                .andExpect(jsonPath("$.rows.length()").value(2))
                .andExpect(jsonPath("$.extra.length()").value(0))
                .andExpect(jsonPath("$.totals.workedHours").value(15.0));

        long ot = body(overtime(ana, "", null, d(4), "15:00", "18:00", "")).get("id").asLong();
        call(post("/api/overtime/" + ot + "/approve"), mgr, null).andExpect(status().isOk());
        overtime(ana, "", null, d(3), "20:00", "21:00", "").andExpect(status().isCreated()); // pendiente: no suma

        String period = "?year=%d&month=%d".formatted(prev.getYear(), prev.getMonthValue());
        JsonNode me = body(call(get("/api/statistics/me" + period), ana, null).andExpect(status().isOk()));
        JsonNode s = me.get("summary");
        assertThat(s.get("scheduledHours").asDouble()).isEqualTo(16.0);
        assertThat(s.get("scheduledHoursToDate").asDouble()).isEqualTo(16.0);
        assertThat(s.get("workedHours").asDouble()).isEqualTo(15.0);
        assertThat(s.get("overtimeHours").asDouble()).isEqualTo(3.0);
        assertThat(s.get("differenceHours").asDouble()).isEqualTo(-1.0);
        assertThat(s.get("shifts").asInt()).isEqualTo(2);
        assertThat(s.get("workedDays").asInt()).isEqualTo(2);
        assertThat(s.get("daysOff").asInt()).isEqualTo(1);
        assertThat(s.get("unrecordedShifts").asInt()).isZero();
        assertThat(me.get("pendingOvertimeHours").asDouble()).isEqualTo(1.0);
        assertThat(me.get("expectedHours").asDouble()).isGreaterThan(160.0);
        assertThat(me.get("days").size()).isEqualTo(3);
        assertThat(me.get("days").get(2).get("dayOff").asBoolean()).isTrue();
        assertThat(me.get("trend").size()).isEqualTo(6);
        assertThat(me.get("trend").get(5).get("overtimeHours").asDouble()).isEqualTo(3.0);

        JsonNode company = body(call(get("/api/statistics/company" + period), mgr, null).andExpect(status().isOk()));
        assertThat(company.get("totals").get("scheduledHours").asDouble()).isEqualTo(24.0);
        assertThat(company.get("totals").get("workedHours").asDouble()).isEqualTo(23.0);
        assertThat(company.get("totals").get("overtimeHours").asDouble()).isEqualTo(3.0);
        assertThat(company.get("employees").size()).isEqualTo(2);
        assertThat(company.get("employeeCount").asInt()).isEqualTo(2);
        assertThat(company.get("pendingOvertime").asLong()).isEqualTo(1);
        assertThat(company.get("types").get(0).get("name").asString()).isEqualTo("Mañana");
        assertThat(company.get("types").get(0).get("shifts").asInt()).isEqualTo(2);
        assertThat(company.get("branches").get(0).get("scheduledHours").asDouble()).isEqualTo(24.0);
        call(get("/api/statistics/employees/" + betoId + period), mgr, null)
                .andExpect(jsonPath("$.summary.scheduledHours").value(8.0))
                .andExpect(jsonPath("$.expectedHours").doesNotExist());
        call(get("/api/statistics/company" + period), ana, null).andExpect(status().isForbidden());
        call(get("/api/statistics/employees/" + betoId + period), ana, null).andExpect(status().isForbidden());
        call(get("/api/statistics/me?year=2026&month=13"), ana, null).andExpect(status().isBadRequest());

        // Los borradores no cuentan como horas programadas
        YearMonth older = prev.minusMonths(1);
        long draft = body(call(post("/api/schedules"), mgr, "{\"year\":%d,\"month\":%d}".formatted(older.getYear(), older.getMonthValue())))
                .get("schedule").get("id").asLong();
        call(post("/api/schedules/" + draft + "/shifts"), mgr, "{\"membershipId\":%d,\"workDate\":\"%s\",\"shiftTypeId\":%d}"
                .formatted(anaId, older.atDay(10), morning)).andExpect(status().isCreated());
        call(get("/api/statistics/company?year=%d&month=%d".formatted(older.getYear(), older.getMonthValue())), mgr, null)
                .andExpect(jsonPath("$.totals.scheduledHours").value(0.0));

        // Informe mensual en Excel
        byte[] xlsx = call(get("/api/statistics/company/export" + period), mgr, null).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        try (var wb = new XSSFWorkbook(new ByteArrayInputStream(xlsx))) {
            var sh = wb.getSheet("Empleados");
            assertThat(sh.getRow(4).getCell(0).getStringCellValue()).isEqualTo("Ana Test");
            assertThat(sh.getRow(4).getCell(5).getNumericCellValue()).isEqualTo(15.0);
            assertThat(sh.getRow(6).getCell(0).getStringCellValue()).isEqualTo("Total");
            assertThat(wb.getSheet("Distribución")).isNotNull();
        }

        // Aislamiento entre empresas
        String other = register();
        call(get("/api/statistics/employees/" + anaId + period), other, null).andExpect(status().isNotFound());
        call(put("/api/work-records/" + anaDay3Record), other, "{\"startTime\":\"06:00\",\"endTime\":\"07:00\"}").andExpect(status().isNotFound());
        call(post("/api/overtime/" + ot + "/cancel"), other, null).andExpect(status().isNotFound());
    }

    // ------------------------------------------------------------------ reportes PDF

    private String pdfText(ResultActions r) throws Exception {
        var res = r.andExpect(status().isOk()).andExpect(content().contentType("application/pdf")).andReturn().getResponse();
        assertThat(res.getHeader("Content-Disposition")).contains(".pdf");
        byte[] bytes = res.getContentAsByteArray();
        assertThat(new String(bytes, 0, 5)).isEqualTo("%PDF-");
        StringBuilder out = new StringBuilder();
        try (var reader = new com.lowagie.text.pdf.PdfReader(bytes)) {
            var ex = new com.lowagie.text.pdf.parser.PdfTextExtractor(reader);
            for (int p = 1; p <= reader.getNumberOfPages(); p++) out.append(ex.getTextFromPage(p)).append('\n');
        }
        return out.toString();
    }

    @Test
    void reportsAreExportedAsPdf() throws Exception {
        call(post("/api/work-records/confirm"), mgr, "{\"shiftIds\":[%d]}".formatted(anaDay3)).andExpect(status().isOk());
        String period = "?year=%d&month=%d".formatted(prev.getYear(), prev.getMonthValue());

        String grid = pdfText(call(get("/api/schedules/" + schedule + "/export?format=pdf"), mgr, null));
        assertThat(grid).contains("Sucursal principal", "Test, Ana", "Test, Beto", "06:00", "Personas trabajando", "versión 1");
        call(get("/api/schedules/" + schedule + "/export?format=pdf"), ana, null).andExpect(status().isForbidden());
        call(get("/api/schedules/" + schedule + "/export"), mgr, null).andExpect(status().isOk())
                .andExpect(content().contentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"));

        String company = pdfText(call(get("/api/statistics/company/export" + period + "&format=pdf"), mgr, null));
        assertThat(company).contains("Informe mensual de horas", "Ana Test", "Beto Test", "Total", "Mañana");
        call(get("/api/statistics/company/export" + period + "&format=pdf"), ana, null).andExpect(status().isForbidden());

        String mine = pdfText(call(get("/api/statistics/me/export" + period), ana, null));
        assertThat(mine).contains("Ana Test", "Detalle por día", "Firma del empleado", "sin registro");
        assertThat(pdfText(call(get("/api/statistics/employees/" + betoId + "/export" + period), mgr, null))).contains("Beto Test");
        call(get("/api/statistics/employees/" + betoId + "/export" + period), ana, null).andExpect(status().isForbidden());
    }
}
