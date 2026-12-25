package com.shiftmanager;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
class Phase2EmployeesIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired JsonMapper json;
    @Autowired JdbcTemplate jdbc;

    private static String email(String p) {
        return p + "-" + UUID.randomUUID().toString().substring(0, 8) + "@test.com";
    }

    private JsonNode body(ResultActions r) throws Exception {
        return json.readTree(r.andReturn().getResponse().getContentAsString());
    }

    private ResultActions call(MockHttpServletRequestBuilder req, String token, String content) throws Exception {
        if (token != null) req.header("Authorization", "Bearer " + token);
        if (content != null) req.contentType(MediaType.APPLICATION_JSON).content(content);
        return mvc.perform(req);
    }

    /** Devuelve el token del encargado de una empresa nueva. */
    private JsonNode registerCompany(String name) throws Exception {
        return body(call(post("/api/auth/register"), null, """
            {"companyName":"%s","timeZone":"UTC","firstName":"Enc","lastName":"Argado",
             "email":"%s","password":"secreta123"}""".formatted(name, email("mgr"))).andExpect(status().isCreated()));
    }

    private JsonNode createEmployee(String token, String mail, String extra) throws Exception {
        return body(call(post("/api/employees"), token, """
            {"firstName":"Juan","lastName":"Gómez","email":"%s"%s}""".formatted(mail, extra))
                .andExpect(status().isCreated()));
    }

    private static String tokenOf(String inviteUrl) {
        return inviteUrl.substring(inviteUrl.lastIndexOf('/') + 1);
    }

    @Test
    void managerInvitesEmployeeWhoAcceptsAndLogsIn() throws Exception {
        String mgr = registerCompany("Kiosco Uno").get("accessToken").asString();
        String mail = email("emp");
        JsonNode created = createEmployee(mgr, mail, """
            ,"work":{"employeeCode":"E-01","position":"Cajero","weeklyHours":36,"hireDate":"2025-03-01"}""");

        assertThat(created.get("employee").get("status").asString()).isEqualTo("INVITED");
        assertThat(created.get("employee").get("role").asString()).isEqualTo("EMPLOYEE");
        assertThat(created.get("employee").get("position").asString()).isEqualTo("Cajero");
        String inviteUrl = created.get("invitation").get("inviteUrl").asString();
        assertThat(inviteUrl).startsWith("http://localhost:5173/invite/");
        String token = tokenOf(inviteUrl);

        // El token en claro no se guarda
        Integer plain = jdbc.queryForObject("select count(*) from invitations where token_hash = ?", Integer.class, token);
        assertThat(plain).isZero();

        // Sin contraseña todavía: no puede ingresar
        call(post("/api/auth/login"), null, "{\"email\":\"" + mail + "\",\"password\":\"cualquiera1\"}")
                .andExpect(status().isUnauthorized());

        call(get("/api/invitations/" + token), null, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.companyName").value("Kiosco Uno"))
                .andExpect(jsonPath("$.email").value(mail));

        JsonNode accepted = body(call(post("/api/invitations/" + token + "/accept"), null, "{\"password\":\"nueva12345\"}")
                .andExpect(status().isOk()));
        assertThat(accepted.get("me").get("role").asString()).isEqualTo("EMPLOYEE");

        // La invitación es de un solo uso
        call(post("/api/invitations/" + token + "/accept"), null, "{\"password\":\"otra123456\"}")
                .andExpect(status().isNotFound());
        call(post("/api/auth/login"), null, "{\"email\":\"" + mail + "\",\"password\":\"nueva12345\"}")
                .andExpect(status().isOk());

        // El empleado no accede a la gestión de empleados
        call(get("/api/employees"), accepted.get("accessToken").asString(), null).andExpect(status().isForbidden());

        long id = created.get("employee").get("id").asLong();
        call(get("/api/employees/" + id), mgr, null).andExpect(jsonPath("$.status").value("ACTIVE"));
    }

    @Test
    void deactivationKeepsRecordsAndRevokesAccess() throws Exception {
        String mgr = registerCompany("Kiosco Baja").get("accessToken").asString();
        String mail = email("baja");
        JsonNode created = createEmployee(mgr, mail, "");
        long id = created.get("employee").get("id").asLong();
        String empToken = body(call(post("/api/invitations/" + tokenOf(created.get("invitation").get("inviteUrl").asString()) + "/accept"),
                null, "{\"password\":\"nueva12345\"}")).get("accessToken").asString();

        call(post("/api/employees/" + id + "/deactivate"), mgr, null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("INACTIVE"));
        call(get("/api/me"), empToken, null).andExpect(status().isUnauthorized());

        // No se lista por defecto, pero el registro sigue existiendo
        call(get("/api/employees"), mgr, null).andExpect(jsonPath("$.length()").value(1));
        call(get("/api/employees?includeInactive=true"), mgr, null).andExpect(jsonPath("$.length()").value(2));
        call(delete("/api/employees/" + id), mgr, null).andExpect(status().is4xxClientError());

        call(post("/api/employees/" + id + "/activate"), mgr, null).andExpect(jsonPath("$.status").value("ACTIVE"));

        JsonNode history = body(call(get("/api/employees/" + id + "/history"), mgr, null).andExpect(status().isOk()));
        assertThat(history.findValuesAsString("action"))
                .containsExactly("EMPLOYEE_ACTIVATED", "EMPLOYEE_DEACTIVATED", "INVITATION_ACCEPTED", "EMPLOYEE_CREATED");
        assertThat(history.get(0).get("actorName").asString()).isEqualTo("Enc Argado");
    }

    @Test
    void companyMustKeepAnActiveManager() throws Exception {
        JsonNode reg = registerCompany("Kiosco Encargado");
        String mgr = reg.get("accessToken").asString();
        long ownId = body(call(get("/api/employees"), mgr, null)).get(0).get("id").asLong();

        call(post("/api/employees/" + ownId + "/deactivate"), mgr, null).andExpect(status().isConflict());
        call(put("/api/employees/" + ownId), mgr, """
            {"firstName":"Enc","lastName":"Argado","role":"EMPLOYEE"}""").andExpect(status().isConflict());

        // Con un segundo encargado, éste sí puede dar de baja al primero... pero nadie a sí mismo
        long second = createEmployee(mgr, email("mgr2"), ",\"role\":\"MANAGER\"").get("employee").get("id").asLong();
        call(post("/api/employees/" + second + "/deactivate"), mgr, null).andExpect(status().isOk());
    }

    @Test
    void onlyTheOwnerAdministersManagers() throws Exception {
        String owner = registerCompany("Kiosco Dueño").get("accessToken").asString();
        long ownerId = body(call(get("/api/employees"), owner, null)).get(0).get("id").asLong();

        // El dueño da el rol de encargado; el encargado entra con su invitación
        JsonNode created = createEmployee(owner, email("enc"), ",\"role\":\"MANAGER\"");
        long encId = created.get("employee").get("id").asLong();
        String enc = body(call(post("/api/invitations/" + tokenOf(created.get("invitation").get("inviteUrl").asString()) + "/accept"),
                null, "{\"password\":\"encargado1\"}")).get("accessToken").asString();
        long empId = createEmployee(enc, email("emp"), "").get("employee").get("id").asLong();
        long otherEnc = createEmployee(owner, email("enc2"), ",\"role\":\"MANAGER\"").get("employee").get("id").asLong();

        // El encargado no da el rol de encargado (ni al crear, ni al editar, ni al aprobar) y no toca a otros encargados
        call(post("/api/employees"), enc, """
            {"firstName":"X","lastName":"Y","email":"%s","role":"MANAGER"}""".formatted(email("x"))).andExpect(status().isForbidden());
        call(put("/api/employees/" + empId), enc, """
            {"firstName":"Juan","lastName":"Gómez","role":"MANAGER"}""").andExpect(status().isForbidden());
        call(put("/api/employees/" + otherEnc), enc, """
            {"firstName":"Juan","lastName":"Gómez","role":"MANAGER","work":{"weeklyHours":10}}""").andExpect(status().isForbidden());
        call(post("/api/employees/" + otherEnc + "/deactivate"), enc, null).andExpect(status().isForbidden());
        call(post("/api/employees/" + ownerId + "/deactivate"), enc, null).andExpect(status().isForbidden());
        // ...pero sí da de baja y reactiva empleados, y tiene las demás funciones de administración
        call(post("/api/employees/" + empId + "/deactivate"), enc, null).andExpect(status().isOk());
        call(post("/api/employees/" + empId + "/activate"), enc, null).andExpect(status().isOk());
        call(get("/api/branches"), enc, null).andExpect(status().isOk());

        // El dueño tiene todo lo del encargado y además administra encargados
        call(get("/api/branches"), owner, null).andExpect(status().isOk());
        call(put("/api/employees/" + otherEnc), owner, """
            {"firstName":"Juan","lastName":"Gómez","role":"EMPLOYEE"}""").andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("EMPLOYEE"));
        call(put("/api/employees/" + empId), owner, """
            {"firstName":"Juan","lastName":"Gómez","role":"MANAGER"}""").andExpect(status().isOk());
        call(post("/api/employees/" + encId + "/deactivate"), owner, null).andExpect(status().isOk());
        call(get("/api/me"), enc, null).andExpect(status().is4xxClientError());

        // El rol de dueño no se asigna a nadie
        call(put("/api/employees/" + otherEnc), owner, """
            {"firstName":"Juan","lastName":"Gómez","role":"OWNER"}""").andExpect(status().isForbidden());
        // y el dueño no se da de baja a sí mismo
        call(post("/api/employees/" + ownerId + "/deactivate"), owner, null).andExpect(status().isConflict());
    }

    @Test
    void employeesAreIsolatedBetweenCompanies() throws Exception {
        String a = registerCompany("Empresa A").get("accessToken").asString();
        String b = registerCompany("Empresa B").get("accessToken").asString();
        long empA = createEmployee(a, email("a"), "").get("employee").get("id").asLong();

        call(get("/api/employees/" + empA), b, null).andExpect(status().isNotFound());
        call(put("/api/employees/" + empA), b, "{\"firstName\":\"X\",\"lastName\":\"Y\",\"role\":\"EMPLOYEE\"}")
                .andExpect(status().isNotFound());
        call(post("/api/employees/" + empA + "/deactivate"), b, null).andExpect(status().isNotFound());
        call(get("/api/employees/" + empA + "/history"), b, null).andExpect(status().isNotFound());
        call(get("/api/employees"), b, null).andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void existingUserJoinsSecondCompanyOnlyAfterAcceptingWithTheirPassword() throws Exception {
        JsonNode regA = registerCompany("Primera");
        String mgrA = regA.get("accessToken").asString();
        String mgrAEmail = regA.get("me").get("email").asString();
        String mgrB = registerCompany("Segunda").get("accessToken").asString();

        JsonNode created = createEmployee(mgrB, mgrAEmail, "");
        // Aunque ya tenga cuenta, hasta que acepte figura invitado y no entra a la empresa nueva
        assertThat(created.get("employee").get("status").asString()).isEqualTo("INVITED");
        assertThat(body(call(get("/api/me"), mgrA, null)).get("companies").size()).isEqualTo(1);
        String url = created.get("invitation").get("inviteUrl").asString();
        String invite = "/api/invitations/" + url.substring(url.lastIndexOf('/') + 1);
        call(get(invite), null, null).andExpect(jsonPath("$.existingAccount").value(true));
        // El enlace solo no alcanza: hace falta la contraseña de esa cuenta (y no se la puede cambiar)
        call(post(invite + "/accept"), null, "{\"password\":\"otra-clave-9\"}").andExpect(status().isUnauthorized());
        call(post(invite + "/accept"), null, "{\"password\":\"secreta123\"}").andExpect(status().isOk());
        call(post(invite + "/accept"), null, "{\"password\":\"secreta123\"}").andExpect(status().isNotFound());
        assertThat(created.get("employee").get("namesEditable").asBoolean()).isFalse();
        // El encargado de B no puede renombrar a alguien que también pertenece a A
        call(put("/api/employees/" + created.get("employee").get("id").asLong()), mgrB,
                "{\"firstName\":\"Otro\",\"lastName\":\"Nombre\",\"role\":\"EMPLOYEE\"}").andExpect(status().isConflict());

        JsonNode me = body(call(get("/api/me"), mgrA, null));
        assertThat(me.get("companies").size()).isEqualTo(2);
        // Duplicado en la misma empresa
        call(post("/api/employees"), mgrB, "{\"firstName\":\"A\",\"lastName\":\"B\",\"email\":\"" + mgrAEmail + "\"}")
                .andExpect(status().isConflict());
    }

    @Test
    void updateValidatesAndAuditsChanges() throws Exception {
        String mgr = registerCompany("Kiosco Datos").get("accessToken").asString();
        long id = createEmployee(mgr, email("datos"), ",\"work\":{\"employeeCode\":\"A1\"}").get("employee").get("id").asLong();
        createEmployee(mgr, email("otro"), ",\"work\":{\"employeeCode\":\"B1\"}");

        call(put("/api/employees/" + id), mgr, """
            {"firstName":"Juan","lastName":"Gómez","role":"EMPLOYEE","work":{"employeeCode":"b1"}}""")
                .andExpect(status().isConflict());
        call(put("/api/employees/" + id), mgr, """
            {"firstName":"Juan","lastName":"Gómez","role":"EMPLOYEE","work":{"weeklyHours":200,"hireDate":"2999-01-01"}}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors['work.weeklyHours']").exists())
                .andExpect(jsonPath("$.errors['work.hireDate']").exists());
        call(put("/api/employees/" + id), mgr, """
            {"firstName":"Juan Carlos","lastName":"Gómez","role":"EMPLOYEE","work":{"employeeCode":"A1","position":"Repositor"}}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("Juan Carlos"))
                .andExpect(jsonPath("$.position").value("Repositor"));

        JsonNode history = body(call(get("/api/employees/" + id + "/history"), mgr, null));
        assertThat(history.get(0).get("action").asString()).isEqualTo("EMPLOYEE_UPDATED");
        assertThat(history.get(0).get("details").asString()).contains("Repositor").contains("Juan Carlos");
    }

    @Test
    void resendingInvitationInvalidatesPreviousLink() throws Exception {
        String mgr = registerCompany("Kiosco Reenvío").get("accessToken").asString();
        JsonNode created = createEmployee(mgr, email("reenv"), "");
        long id = created.get("employee").get("id").asLong();
        String oldToken = tokenOf(created.get("invitation").get("inviteUrl").asString());

        String newToken = tokenOf(body(call(post("/api/employees/" + id + "/invitation"), mgr, null)
                .andExpect(status().isOk())).get("inviteUrl").asString());

        call(get("/api/invitations/" + oldToken), null, null).andExpect(status().isNotFound());
        call(get("/api/invitations/" + newToken), null, null).andExpect(status().isOk());
        call(get("/api/invitations/no-existe"), null, null).andExpect(status().isNotFound());
    }
}
