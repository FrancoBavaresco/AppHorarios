package com.shiftmanager;

import com.shiftmanager.auth.GoogleTokenVerifier;
import com.shiftmanager.common.error.InvalidRequestException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Link de unión con aprobación del encargado e inicio de sesión con Google (verificador de Google simulado). */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfig.class, JoinLinkIntegrationTest.GoogleConfig.class})
class JoinLinkIntegrationTest {

    /** Credencial simulada: "fake:sub|email|nombre|apellido". */
    static class FakeGoogle extends GoogleTokenVerifier {
        FakeGoogle() { super("test-client"); }

        @Override
        public GoogleIdentity verify(String credential) {
            if (credential == null || !credential.startsWith("fake:")) throw new InvalidRequestException("Credencial de Google inválida.");
            String[] p = credential.substring(5).split("\\|");
            return new GoogleIdentity(p[0], p[1], p[2], p[3]);
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class GoogleConfig {
        @Bean @Primary GoogleTokenVerifier fakeGoogle() { return new FakeGoogle(); }
    }

    @Autowired MockMvc mvc;
    @Autowired JsonMapper json;
    @Autowired org.springframework.jdbc.core.JdbcTemplate jdbc;

    String mgr, mgrEmail, code;

    private static String email(String p) {
        return p + "-" + UUID.randomUUID().toString().substring(0, 8) + "@test.com";
    }

    private static String google(String email, String first) {
        return "fake:sub-" + email + "|" + email + "|" + first + "|Google";
    }

    private ResultActions call(MockHttpServletRequestBuilder req, String token, String content) throws Exception {
        if (token != null) req.header("Authorization", "Bearer " + token);
        if (content != null) req.contentType(MediaType.APPLICATION_JSON).content(content);
        return mvc.perform(req);
    }

    private JsonNode body(ResultActions r) throws Exception {
        return json.readTree(r.andReturn().getResponse().getContentAsString());
    }

    @BeforeEach
    void setUp() throws Exception {
        mgrEmail = email("mgr");
        mgr = body(call(post("/api/auth/register"), null, """
                {"companyName":"Unión SA","timeZone":"America/Argentina/Buenos_Aires","firstName":"Eva",
                 "lastName":"Encargada","email":"%s","password":"secreto123"}""".formatted(mgrEmail))
                .andExpect(status().isCreated())).get("accessToken").asString();
        String url = body(call(get("/api/join-link"), mgr, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(true))).get("url").asString();
        assertThat(url).contains("/join/");
        code = url.substring(url.lastIndexOf('/') + 1);
    }

    @Test
    void joinWithPasswordWaitsForApprovalAndThenEnters() throws Exception {
        call(get("/api/join/" + code), null, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.companyName").value("Unión SA"))
                .andExpect(jsonPath("$.googleEnabled").value(true));

        String ana = email("ana");
        String join = """
                {"firstName":"Ana","lastName":"Uno","email":"%s","password":"anaclave1"}""".formatted(ana);
        call(post("/api/join/" + code), null, join).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.token").doesNotExist());
        // Repetir no duplica la solicitud
        call(post("/api/join/" + code), null, join).andExpect(jsonPath("$.status").value("PENDING"));

        // Mientras está pendiente no puede entrar
        call(post("/api/auth/login"), null, """
                {"email":"%s","password":"anaclave1"}""".formatted(ana))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("esperando la aprobación")));

        // El encargado recibe el aviso y ve la solicitud
        call(get("/api/notifications"), mgr, null).andExpect(jsonPath("$[0].type").value("JOIN_REQUESTED"));
        JsonNode list = body(call(get("/api/join-requests"), mgr, null).andExpect(status().isOk()));
        assertThat(list.size()).isEqualTo(1);
        assertThat(list.get(0).get("via").asString()).isEqualTo("PASSWORD");
        long id = list.get(0).get("id").asLong();

        // Un empleado no puede gestionar el link ni las solicitudes
        long empId = body(call(post("/api/join-requests/" + id + "/approve"), mgr, "{\"weeklyHours\":36}").andExpect(status().isOk())
                .andExpect(jsonPath("$.weeklyHours").value(36))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.email").value(ana))).get("id").asLong();
        call(post("/api/join-requests/" + id + "/approve"), mgr, "{}").andExpect(status().isConflict());
        assertThat(body(call(get("/api/join-requests"), mgr, null)).size()).isZero();

        String anaToken = body(call(post("/api/auth/login"), null, """
                {"email":"%s","password":"anaclave1"}""".formatted(ana)).andExpect(status().isOk())).get("accessToken").asString();
        call(get("/api/me"), anaToken, null).andExpect(jsonPath("$.role").value("EMPLOYEE"));
        call(get("/api/notifications"), anaToken, null).andExpect(jsonPath("$[0].type").value("JOIN_APPROVED"));
        call(get("/api/join-link"), anaToken, null).andExpect(status().isForbidden());
        call(get("/api/join-requests"), anaToken, null).andExpect(status().isForbidden());

        // Queda en el historial como alta
        call(get("/api/employees/" + empId + "/history"), mgr, null)
                .andExpect(jsonPath("$[*].action").value(org.hamcrest.Matchers.hasItem("EMPLOYEE_CREATED")));

        // Ya miembro: el link vuelve a dejarla entrar directo
        call(post("/api/join/" + code), null, join).andExpect(jsonPath("$.status").value("MEMBER"))
                .andExpect(jsonPath("$.token.accessToken").exists());
    }

    /** El link es público: una ráfaga de pedidos tiene tope y un solo aviso; el encargado los rechaza juntos. */
    @Test
    void joinRequestsAreCappedAndNotifiedOnce() throws Exception {
        String join = "{\"firstName\":\"F\",\"lastName\":\"Falso\",\"email\":\"%s\",\"password\":\"falsaclave1\"}";
        String first = email("f");
        call(post("/api/join/" + code), null, join.formatted(first)).andExpect(status().isOk());
        call(post("/api/join/" + code), null, join.formatted(email("f"))).andExpect(status().isOk());
        Long company = jdbc.queryForObject("select company_id from join_requests r join users u on u.id = r.user_id where u.email = ?", Long.class, first);
        String notices = "select count(*) from notifications where company_id = ? and type = 'JOIN_REQUESTED'";
        assertThat(jdbc.queryForObject(notices, Integer.class, company)).isEqualTo(1);

        // Completar hasta el tope directo en la base (cada alta cifra una contraseña)
        jdbc.update("""
                with u as (insert into users (email, first_name, last_name)
                           select 'lleno-' || ? || '-' || g || '@test.com', 'F', 'F' from generate_series(1, 48) g returning id)
                insert into join_requests (company_id, user_id, via) select ?, id, 'PASSWORD' from u""", company, company);
        String late = email("tarde");
        call(post("/api/join/" + code), null, join.formatted(late)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("muchos pedidos")));
        assertThat(jdbc.queryForObject("select count(*) from users where email = ?", Integer.class, late)).isZero();
        // Quien ya había pedido no choca con el tope
        call(post("/api/join/" + code), null, join.formatted(first)).andExpect(jsonPath("$.status").value("PENDING"));

        call(post("/api/join-requests/reject-all"), null, null).andExpect(status().isUnauthorized());
        call(post("/api/join-requests/reject-all"), mgr, null).andExpect(status().isNoContent());
        assertThat(body(call(get("/api/join-requests"), mgr, null)).size()).isZero();
        // Sin nada pendiente, el próximo pedido vuelve a avisar
        call(post("/api/join/" + code), null, join.formatted(late)).andExpect(status().isOk());
        assertThat(jdbc.queryForObject(notices, Integer.class, company)).isEqualTo(2);
    }

    @Test
    void googleJoinRejectAndLogin() throws Exception {
        String beto = email("beto");
        // La primera vez con Google hay que elegir una contraseña; sin ella no se crea nada
        call(post("/api/join/" + code + "/google"), null, """
                {"credential":"%s"}""".formatted(google(beto, "Beto"))).andExpect(status().isPreconditionRequired())
                .andExpect(jsonPath("$.passwordStep").value("CREATE")).andExpect(jsonPath("$.email").value(beto));
        assertThat(body(call(get("/api/join-requests"), mgr, null)).size()).isZero();
        call(post("/api/join/" + code + "/google"), null, """
                {"credential":"%s","password":"corta"}""".formatted(google(beto, "Beto"))).andExpect(status().isBadRequest());
        call(post("/api/join/" + code + "/google"), null, """
                {"credential":"%s","password":"betoclave1"}""".formatted(google(beto, "Beto"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"));
        long id = body(call(get("/api/join-requests"), mgr, null)).get(0).get("id").asLong();
        call(post("/api/join-requests/" + id + "/reject"), mgr, null).andExpect(status().isNoContent());
        call(post("/api/auth/google"), null, """
                {"credential":"%s"}""".formatted(google(beto, "Beto"))).andExpect(status().isForbidden());

        // Pide de nuevo y esta vez lo aprueban como encargado
        call(post("/api/join/" + code + "/google"), null, """
                {"credential":"%s"}""".formatted(google(beto, "Beto"))).andExpect(jsonPath("$.status").value("PENDING"));
        id = body(call(get("/api/join-requests"), mgr, null)).get(0).get("id").asLong();
        call(post("/api/join-requests/" + id + "/approve"), mgr, """
                {"role":"MANAGER"}""").andExpect(jsonPath("$.role").value("MANAGER"));
        call(post("/api/auth/google"), null, """
                {"credential":"%s"}""".formatted(google(beto, "Beto"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.me.role").value("MANAGER"));

        // Con el correo y la contraseña que eligió también entra
        call(post("/api/auth/login"), null, """
                {"email":"%s","password":"betoclave1"}""".formatted(beto)).andExpect(status().isOk());

        // Con otra contraseña no puede reclamar una cuenta que entra con Google
        call(post("/api/join/" + code), null, """
                {"firstName":"X","lastName":"Y","email":"%s","password":"otraclave1"}""".formatted(beto))
                .andExpect(status().isUnauthorized());

        // Quien se registró con contraseña la confirma una vez para vincular Google; después entra directo
        String eva = google(mgrEmail, "Eva");
        call(post("/api/auth/google"), null, "{\"credential\":\"%s\"}".formatted(eva)).andExpect(status().isPreconditionRequired())
                .andExpect(jsonPath("$.passwordStep").value("CONFIRM"));
        call(post("/api/auth/google"), null, "{\"credential\":\"%s\",\"password\":\"equivocada1\"}".formatted(eva))
                .andExpect(status().isUnauthorized());
        call(post("/api/auth/google"), null, "{\"credential\":\"%s\"}".formatted(eva)).andExpect(status().isPreconditionRequired());
        call(post("/api/auth/google"), null, "{\"credential\":\"%s\",\"password\":\"secreto123\"}".formatted(eva))
                .andExpect(status().isOk()).andExpect(jsonPath("$.me.role").value("OWNER"));
        call(post("/api/auth/google"), null, "{\"credential\":\"%s\"}".formatted(eva)).andExpect(status().isOk());
        call(post("/api/auth/login"), null, """
                {"email":"%s","password":"secreto123"}""".formatted(mgrEmail)).andExpect(status().isOk());
        // Google de alguien sin cuenta: no se crea nada, se sugiere pedir el link
        call(post("/api/auth/google"), null, """
                {"credential":"%s"}""".formatted(google(email("nadie"), "Nadie"))).andExpect(status().isNotFound());
        call(get("/api/auth/config"), null, null).andExpect(jsonPath("$.googleClientId").value("test-client"));
    }

    /** Cuenta anterior a esta regla (solo Google): al entrar elige su contraseña, una sola vez. */
    @Test
    void oldGoogleOnlyAccountChoosesPasswordOnNextLogin() throws Exception {
        jdbc.update("update users set password_hash = null, google_subject = ? where email = ?", "sub-" + mgrEmail, mgrEmail);
        String eva = google(mgrEmail, "Eva");
        call(post("/api/auth/google"), null, "{\"credential\":\"%s\"}".formatted(eva)).andExpect(status().isPreconditionRequired())
                .andExpect(jsonPath("$.passwordStep").value("CREATE"));
        call(post("/api/auth/google"), null, "{\"credential\":\"%s\",\"password\":\"evanueva1\"}".formatted(eva)).andExpect(status().isOk());
        call(post("/api/auth/google"), null, "{\"credential\":\"%s\"}".formatted(eva)).andExpect(status().isOk());
        call(post("/api/auth/login"), null, """
                {"email":"%s","password":"evanueva1"}""".formatted(mgrEmail)).andExpect(status().isOk());
    }

    /** Vincular Google no sirve para probar contraseñas sin límite. */
    @Test
    void linkingGoogleIsThrottled() throws Exception {
        String wrong = "{\"credential\":\"%s\",\"password\":\"equivocada1\"}".formatted(google(mgrEmail, "Eva"));
        for (int i = 0; i < 5; i++) call(post("/api/auth/google"), null, wrong).andExpect(status().isUnauthorized());
        call(post("/api/auth/google"), null, wrong).andExpect(status().isTooManyRequests());
    }

    @Test
    void regenerateAndDisableInvalidateTheLinkAndGoogleRegister() throws Exception {
        String newUrl = body(call(post("/api/join-link/regenerate"), mgr, null).andExpect(status().isOk())).get("url").asString();
        call(get("/api/join/" + code), null, null).andExpect(status().isNotFound());
        String newCode = newUrl.substring(newUrl.lastIndexOf('/') + 1);
        call(get("/api/join/" + newCode), null, null).andExpect(status().isOk());
        call(put("/api/join-link"), mgr, "{\"enabled\":false}").andExpect(jsonPath("$.enabled").value(false));
        call(get("/api/join/" + newCode), null, null).andExpect(status().isNotFound());
        call(post("/api/join/" + newCode), null, """
                {"firstName":"A","lastName":"B","email":"%s","password":"clave1234"}""".formatted(email("x")))
                .andExpect(status().isNotFound());

        // Alta de empresa con Google
        String owner = email("duenio");
        call(post("/api/auth/register/google"), null, """
                {"credential":"%s","companyName":"Google SRL","timeZone":"America/Argentina/Buenos_Aires"}"""
                .formatted(google(owner, "Dueño"))).andExpect(status().isPreconditionRequired())
                .andExpect(jsonPath("$.passwordStep").value("CREATE"));
        call(post("/api/auth/register/google"), null, """
                {"credential":"%s","companyName":"Google SRL","timeZone":"America/Argentina/Buenos_Aires","password":"duenioclave1"}"""
                .formatted(google(owner, "Dueño"))).andExpect(status().isCreated())
                .andExpect(jsonPath("$.me.role").value("OWNER"));
        call(post("/api/auth/register/google"), null, """
                {"credential":"%s","companyName":"Otra","timeZone":"America/Argentina/Buenos_Aires"}"""
                .formatted(google(owner, "Dueño"))).andExpect(status().isConflict());
    }
}
