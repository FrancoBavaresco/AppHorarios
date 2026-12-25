package com.shiftmanager.admin;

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

import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "app.admin.emails=soporte-panel@test.com")
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
class AdminPanelIntegrationTest {
    private static final String ADMIN = "soporte-panel@test.com";

    @Autowired MockMvc mvc;
    @Autowired JsonMapper json;
    @Autowired AdminSetupCodes setupCodes;
    @Autowired com.shiftmanager.auth.UserRepository users;

    private ResultActions call(MockHttpServletRequestBuilder req, String token, String content) throws Exception {
        if (token != null) req.header("Authorization", "Bearer " + token);
        if (content != null) req.contentType(MediaType.APPLICATION_JSON).content(content);
        return mvc.perform(req);
    }

    private JsonNode body(ResultActions r) throws Exception {
        return json.readTree(r.andReturn().getResponse().getContentAsString());
    }

    private String register(String company, String email) throws Exception {
        return body(call(post("/api/auth/register"), null, """
            {"companyName":"%s","timeZone":"America/Argentina/Buenos_Aires","firstName":"Ana","lastName":"Dueña",
             "email":"%s","password":"secreta123"}""".formatted(company, email)).andExpect(status().isCreated()))
                .get("accessToken").asString();
    }

    private ResultActions adminLogin(String email, String password, String code) throws Exception {
        return call(post("/api/admin/auth/login"), null, """
            {"email":"%s","password":"%s"%s}""".formatted(email, password, code == null ? "" : ",\"code\":\"" + code + "\""));
    }

    private ResultActions setupLogin(String setupCode, String code) throws Exception {
        return call(post("/api/admin/auth/login"), null, """
            {"email":"%s","password":"secreta123","setupCode":"%s"%s}""".formatted(ADMIN, setupCode, code == null ? "" : ",\"code\":\"" + code + "\""));
    }

    @Test
    void supportPanelNeedsTwoFactorsAndShowsNoPersonalData() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 6);
        register("Soporte " + suffix, ADMIN);
        String clientEmail = "dueno-" + suffix + "@test.com";
        String client = register("Cliente " + suffix, clientEmail);
        long zoe = body(call(post("/api/employees"), client, """
            {"firstName":"Zoe","lastName":"Privada","email":"zoe-%s@test.com"}""".formatted(suffix)).andExpect(status().isCreated()))
                .get("employee").get("id").asLong();
        // Un turno de Zoe sola este mes: genera una alerta «una sola persona» con su nombre en el mensaje
        YearMonth month = YearMonth.now(ZoneId.of("America/Argentina/Buenos_Aires"));
        long branch = body(call(get("/api/branches"), client, null)).get(0).get("id").asLong();
        long type = body(call(get("/api/shift-types"), client, null)).get(0).get("id").asLong();
        long sched = body(call(post("/api/schedules"), client, "{\"branchId\":%d,\"year\":%d,\"month\":%d}"
                .formatted(branch, month.getYear(), month.getMonthValue())).andExpect(status().isCreated())).get("schedule").get("id").asLong();
        call(post("/api/schedules/" + sched + "/shifts"), client, "{\"membershipId\":%d,\"workDate\":\"%s\",\"shiftTypeId\":%d}"
                .formatted(zoe, month.atEndOfMonth(), type)).andExpect(status().isCreated());

        // Sin sesión, con contraseña errónea o con un correo no habilitado: nada
        call(get("/api/admin/companies"), null, null).andExpect(status().isUnauthorized());
        adminLogin(ADMIN, "mal", null).andExpect(status().isUnauthorized());
        adminLogin(clientEmail, "secreta123", null).andExpect(status().isUnauthorized());

        // Primera vez: la contraseña no alcanza (el registro no verifica el correo), hace falta el código del log
        adminLogin(ADMIN, "secreta123", null).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("SETUP_REQUIRED"))
                .andExpect(jsonPath("$.secret").doesNotExist());
        setupLogin("inventado", null).andExpect(status().isUnauthorized());
        String setup = setupCodes.codeFor(users.findByEmail(ADMIN).orElseThrow().getId());
        // Después devuelve la clave para la app autenticadora y se confirma con un código
        JsonNode enroll = body(setupLogin(setup, null).andExpect(status().isOk()));
        assertThat(enroll.get("status").asString()).isEqualTo("ENROLL");
        String secret = enroll.get("secret").asString();
        assertThat(enroll.get("otpauthUrl").asString()).startsWith("otpauth://totp/").contains(secret);
        setupLogin(setup, "000000").andExpect(status().isUnauthorized());
        String code = Totp.code(secret, Totp.step(Instant.now()));
        String token = body(setupLogin(setup, code).andExpect(jsonPath("$.status").value("OK")))
                .get("accessToken").asString();
        // El mismo código no sirve dos veces
        adminLogin(ADMIN, "secreta123", code).andExpect(status().isUnauthorized());
        // Ya confirmado: pide el código, sin volver a mostrar la clave
        adminLogin(ADMIN, "secreta123", null).andExpect(jsonPath("$.status").value("CODE_REQUIRED"))
                .andExpect(jsonPath("$.secret").doesNotExist());

        // La sesión de soporte no entra a las pantallas de empresa, y una de empresa no entra al panel
        call(get("/api/me"), token, null).andExpect(status().isUnauthorized());
        call(get("/api/employees"), token, null).andExpect(status().is4xxClientError());
        call(get("/api/admin/companies"), client, null).andExpect(status().isForbidden());

        // Lista y diagnóstico: cifras y estados, sin nombres ni correos del personal
        call(get("/api/admin/overview"), token, null).andExpect(status().isOk());
        JsonNode list = body(call(get("/api/admin/companies"), token, null).andExpect(status().isOk()));
        long id = -1;
        for (JsonNode c : list) if (c.get("name").asString().equals("Cliente " + suffix)) id = c.get("id").asLong();
        assertThat(id).isPositive();
        String detail = call(get("/api/admin/companies/" + id), token, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.people.owners").value(1))
                .andExpect(jsonPath("$.people.invited").value(1))
                .andExpect(jsonPath("$.branches.length()").value(1))
                // Alertas del mes: solo cantidades por tipo, nunca el mensaje (que nombra a Zoe)
                .andExpect(jsonPath("$.branches[0].alerts.ALONE").value(1))
                .andExpect(jsonPath("$.findings").isArray())
                .andReturn().getResponse().getContentAsString();
        assertThat(detail).doesNotContain("Zoe", "Privada", "zoe-", clientEmail, "Ana");
        call(get("/api/admin/companies/999999"), token, null).andExpect(status().isNotFound());
    }
}
