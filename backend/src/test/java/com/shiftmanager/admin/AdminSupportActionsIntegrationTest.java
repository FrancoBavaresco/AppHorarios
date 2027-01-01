package com.shiftmanager.admin;

import com.shiftmanager.TestcontainersConfig;
import com.shiftmanager.notification.Mailer;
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

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Acciones de soporte: desbloquear ingresos, reenviar invitaciones vencidas y mandar un enlace para restablecer la contraseña. */
@SpringBootTest(properties = "app.admin.emails=soporte-acciones@test.com")
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
class AdminSupportActionsIntegrationTest {
    private static final String ADMIN = "soporte-acciones@test.com";

    @Autowired MockMvc mvc;
    @Autowired JsonMapper json;
    @Autowired JdbcTemplate db;
    @Autowired AdminSetupCodes setupCodes;
    @Autowired com.shiftmanager.auth.UserRepository users;
    @MockitoBean Mailer mailer;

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

    private ResultActions login(String email, String password) throws Exception {
        return call(post("/api/auth/login"), null, """
            {"email":"%s","password":"%s"}""".formatted(email, password));
    }

    private String adminToken() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 6);
        register("Soporte " + suffix, ADMIN);
        String req = """
            {"email":"%s","password":"secreta123","setupCode":"%s"%s}""";
        String setup = setupCodes.codeFor(users.findByEmail(ADMIN).orElseThrow().getId());
        String secret = body(call(post("/api/admin/auth/login"), null, req.formatted(ADMIN, setup, ""))).get("secret").asString();
        String code = Totp.code(secret, Totp.step(Instant.now()));
        return body(call(post("/api/admin/auth/login"), null, req.formatted(ADMIN, setup, ",\"code\":\"" + code + "\"")))
                .get("accessToken").asString();
    }

    private List<Mailer.Mail> sentMails() {
        ArgumentCaptor<Mailer.Mail> captor = ArgumentCaptor.forClass(Mailer.Mail.class);
        verify(mailer, atLeast(0)).sendAsync(captor.capture());
        return captor.getAllValues();
    }

    @Test
    void safeSupportActions() throws Exception {
        when(mailer.enabled()).thenReturn(true);
        String admin = adminToken();
        String suffix = UUID.randomUUID().toString().substring(0, 6);
        String ownerEmail = "cliente-" + suffix + "@test.com";
        String owner = register("Cliente " + suffix, ownerEmail);
        long companyId = body(call(get("/api/me"), owner, null)).get("companyId").asLong();
        db.update("update users set email_verified_at = now() where email = ?", ownerEmail); // si no, no salen invitaciones
        String zoe = "zoe-" + suffix + "@test.com";
        call(post("/api/employees"), owner, """
            {"firstName":"Zoe","lastName":"Privada","email":"%s"}""".formatted(zoe)).andExpect(status().isCreated());
        String base = "/api/admin/companies/" + companyId;

        // Una sesión de empresa no puede usar las acciones
        call(post(base + "/unlock"), owner, null).andExpect(status().isForbidden());

        // Desbloquear: tras 5 contraseñas erróneas el dueño queda frenado; el soporte lo libera
        for (int i = 0; i < 5; i++) login(ownerEmail, "equivocada").andExpect(status().isUnauthorized());
        login(ownerEmail, "secreta123").andExpect(status().isTooManyRequests());
        call(post(base + "/unlock"), admin, null).andExpect(status().isOk()).andExpect(jsonPath("$.count").value(1));
        login(ownerEmail, "secreta123").andExpect(status().isOk());

        // Reenviar invitaciones vencidas: se manda una nueva por correo, el enlace no vuelve en la respuesta
        db.update("update invitations set expires_at = now() - interval '1 day' where company_id = ?", companyId);
        clearInvocations(mailer);
        String resent = call(post(base + "/resend-invitations"), admin, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(1)).andReturn().getResponse().getContentAsString();
        assertThat(resent).doesNotContain("/invite/").doesNotContain(zoe);
        assertThat(sentMails()).extracting(Mailer.Mail::to).containsExactly(zoe);
        call(post(base + "/resend-invitations"), admin, null).andExpect(jsonPath("$.count").value(0));

        // Restablecer contraseña: solo personas activas de esa empresa; el enlace va al correo y sirve una vez
        call(post(base + "/password-reset"), admin, "{\"email\":\"nadie-" + suffix + "@test.com\"}").andExpect(status().isNotFound());
        call(post(base + "/password-reset"), admin, "{\"email\":\"" + ADMIN + "\"}").andExpect(status().isNotFound());
        clearInvocations(mailer);
        String sent = call(post(base + "/password-reset"), admin, "{\"email\":\"" + ownerEmail.toUpperCase() + "\"}")
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(sent).doesNotContain("/reset/");
        Mailer.Mail mail = sentMails().getFirst();
        assertThat(mail.to()).isEqualTo(ownerEmail);
        Matcher m = Pattern.compile("/reset/([A-Za-z0-9_-]+)").matcher(mail.text());
        assertThat(m.find()).isTrue();
        String token = m.group(1);
        call(get("/api/auth/password-reset/" + token), null, null).andExpect(jsonPath("$.email").value(ownerEmail));
        call(post("/api/auth/password-reset/" + token), null, "{\"password\":\"corta\"}").andExpect(status().isBadRequest());
        call(post("/api/auth/password-reset/" + token), null, "{\"password\":\"nueva-clave-1\"}").andExpect(status().isNoContent());
        call(post("/api/auth/password-reset/" + token), null, "{\"password\":\"otra-clave-2\"}").andExpect(status().isNotFound());
        login(ownerEmail, "secreta123").andExpect(status().isUnauthorized());
        login(ownerEmail, "nueva-clave-1").andExpect(status().isOk());
        // Las sesiones abiertas antes del cambio dejan de valer
        db.update("update users set sessions_valid_from = now() + interval '1 minute' where email = ?", ownerEmail);
        call(get("/api/me"), owner, null).andExpect(status().isUnauthorized());
        db.update("update users set sessions_valid_from = null where email = ?", ownerEmail);

        // Todo queda auditado sin empresa (no aparece en el historial de la empresa)
        assertThat(db.queryForObject("""
            select count(*) from audit_logs where company_id is null and action in
              ('ADMIN_UNLOCK_LOGINS', 'ADMIN_INVITATIONS_RESENT', 'ADMIN_PASSWORD_RESET_SENT', 'PASSWORD_RESET')
            """, Long.class)).isGreaterThanOrEqualTo(4);

        // Sin correo en el servidor no se puede mandar nada
        when(mailer.enabled()).thenReturn(false);
        call(post(base + "/resend-invitations"), admin, null).andExpect(status().isConflict());
        call(post(base + "/password-reset"), admin, "{\"email\":\"" + ownerEmail + "\"}").andExpect(status().isConflict());
    }
}
