package com.shiftmanager;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
class Phase1IntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired JsonMapper json;
    @Autowired JdbcTemplate jdbc;

    private JsonNode register(String company, String email) throws Exception {
        String body = """
            {"companyName":"%s","timeZone":"America/Argentina/Buenos_Aires",
             "firstName":"Ana","lastName":"Pérez","email":"%s","password":"secreta123"}
            """.formatted(company, email);
        String res = mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(res);
    }

    private static String unique(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().substring(0, 8) + "@test.com";
    }

    @Test
    void registerCreatesCompanyWithManagerAndAudit() throws Exception {
        String email = unique("enc");
        JsonNode r = register("Panadería Sol", email);
        assertThat(r.get("me").get("role").asString()).isEqualTo("OWNER"); // quien registra la empresa es su dueño
        String token = r.get("accessToken").asString();

        mvc.perform(get("/api/company").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Panadería Sol"));

        long companyId = r.get("me").get("companyId").asLong();
        Integer audits = jdbc.queryForObject(
                "select count(*) from audit_logs where company_id = ? and action = 'COMPANY_REGISTERED'",
                Integer.class, companyId);
        assertThat(audits).isEqualTo(1);
        String hash = jdbc.queryForObject("select password_hash from users where email = ?", String.class, email);
        assertThat(hash).startsWith("{bcrypt}");
    }

    @Test
    void loginWorksAndRejectsWrongPassword() throws Exception {
        String email = unique("login");
        register("Café Luna", email);
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email.toUpperCase() + "\",\"password\":\"secreta123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty());
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"incorrecta\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void repeatedWrongPasswordsLockTheAccountForAWhile() throws Exception {
        String email = unique("brute");
        register("Café Sol", email);
        String wrong = "{\"email\":\"" + email + "\",\"password\":\"incorrecta\"}";
        for (int i = 0; i < 5; i++) {
            mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(wrong))
                    .andExpect(status().isUnauthorized());
        }
        // Bloqueado: ni la contraseña correcta entra, ni por el link para sumarse.
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email.toUpperCase() + "\",\"password\":\"secreta123\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.startsWith("Demasiados intentos fallidos")));
        mvc.perform(post("/api/join/cualquiera").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"firstName\":\"A\",\"lastName\":\"B\",\"email\":\"" + email + "\",\"password\":\"secreta123\"}"))
                .andExpect(status().isTooManyRequests());
        // Otro correo no se ve afectado.
        String other = unique("ok");
        register("Café Mar", other);
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + other + "\",\"password\":\"secreta123\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void duplicateEmailIsRejected() throws Exception {
        String email = unique("dup");
        register("Uno", email);
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content("""
                {"companyName":"Dos","timeZone":"UTC","firstName":"A","lastName":"B",
                 "email":"%s","password":"secreta123"}""".formatted(email)))
                .andExpect(status().isConflict());
    }

    @Test
    void companiesAreIsolated() throws Exception {
        JsonNode a = register("Empresa A", unique("a"));
        JsonNode b = register("Empresa B", unique("b"));
        String tokenA = a.get("accessToken").asString();
        long companyB = b.get("me").get("companyId").asLong();

        // A no puede cambiar a la empresa B
        mvc.perform(post("/api/auth/switch-company/" + companyB).header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isForbidden());
        // Los miembros listados por A son solo los de A
        mvc.perform(get("/api/memberships").header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].email").value(a.get("me").get("email").asString()));
        // A actualiza su empresa; B no cambia
        mvc.perform(put("/api/company").header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Empresa A2\",\"timeZone\":\"UTC\"}"))
                .andExpect(status().isOk());
        String nameB = jdbc.queryForObject("select name from companies where id = ?", String.class, companyB);
        assertThat(nameB).isEqualTo("Empresa B");
    }

    @Test
    void employeeCannotUseManagerEndpoints() throws Exception {
        JsonNode a = register("Empresa Roles", unique("mgr"));
        long companyId = a.get("me").get("companyId").asLong();
        long userId = a.get("me").get("userId").asLong();
        jdbc.update("update memberships set role = 'EMPLOYEE' where user_id = ? and company_id = ?", userId, companyId);
        String token = a.get("accessToken").asString();

        // El rol se lee de la base en cada request: el token viejo ya no da permisos de encargado
        mvc.perform(get("/api/memberships").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/company").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
    }

    @Test
    void deactivatedMembershipInvalidatesToken() throws Exception {
        JsonNode a = register("Empresa Baja", unique("baja"));
        String token = a.get("accessToken").asString();
        jdbc.update("update memberships set active = false where user_id = ?", a.get("me").get("userId").asLong());
        mvc.perform(get("/api/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void protectedEndpointsRequireToken() throws Exception {
        mvc.perform(get("/api/me")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/company").header("Authorization", "Bearer basura")).andExpect(status().isUnauthorized());
    }

    @Test
    void validationErrorsAreReported() throws Exception {
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content("""
                {"companyName":"","timeZone":"Marte/Olympus","firstName":"A","lastName":"B",
                 "email":"no-es-mail","password":"123"}"""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.companyName").exists())
                .andExpect(jsonPath("$.errors.timeZone").exists())
                .andExpect(jsonPath("$.errors.email").exists())
                .andExpect(jsonPath("$.errors.password").exists());
    }
}
