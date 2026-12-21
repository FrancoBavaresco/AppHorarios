package com.shiftmanager.company;

import com.shiftmanager.TestcontainersConfig;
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

/** Apariencia de la empresa: la ven todos los miembros, solo el dueño la cambia; el logo se valida por su contenido. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
class BrandingIntegrationTest {
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0d, 0x0a, 0x1a, 0x0a, 0, 0, 0, 0};

    @Autowired MockMvc mvc;
    @Autowired JsonMapper json;
    @Autowired JdbcTemplate db;

    private ResultActions call(MockHttpServletRequestBuilder req, String token, String content) throws Exception {
        if (token != null) req.header("Authorization", "Bearer " + token);
        if (content != null) req.contentType(MediaType.APPLICATION_JSON).content(content);
        return mvc.perform(req);
    }

    private JsonNode body(ResultActions r) throws Exception {
        return json.readTree(r.andReturn().getResponse().getContentAsString());
    }

    @Test
    void ownerCustomizesAndMembersSeeIt() throws Exception {
        String s = UUID.randomUUID().toString().substring(0, 6);
        String owner = body(call(post("/api/auth/register"), null, """
                {"companyName":"Marca %s","timeZone":"America/Argentina/Buenos_Aires","firstName":"Ana","lastName":"Dueña",
                 "email":"marca-%s@test.com","password":"secreta123"}""".formatted(s, s)).andExpect(status().isCreated()))
                .get("accessToken").asString();
        // Un encargado (no dueño) y una empleada con cuenta
        JsonNode mgr = body(call(post("/api/employees"), owner, """
                {"firstName":"Beto","lastName":"Encargado","email":"beto-%s@test.com","role":"MANAGER"}""".formatted(s))
                .andExpect(status().isCreated()));
        String mgrUrl = mgr.get("invitation").get("inviteUrl").asString();
        String manager = body(call(post("/api/invitations/" + mgrUrl.substring(mgrUrl.lastIndexOf('/') + 1) + "/accept"), null,
                "{\"password\":\"encargado123\"}")).get("accessToken").asString();

        // Sin personalizar: todo por defecto
        call(get("/api/company/branding"), owner, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.brandColor").isEmpty()).andExpect(jsonPath("$.hasLogo").value(false));
        call(get("/api/company/branding/logo"), owner, null).andExpect(status().isNotFound());

        // Solo el dueño la cambia
        String colors = "{\"brandColor\":\"#1D4ED8\",\"headerColor\":\"#0f172a\",\"headerColorDark\":\"#000000\",\"backgroundColor\":\"#f0f9ff\"}";
        call(put("/api/company/branding"), manager, colors).andExpect(status().isForbidden());
        call(put("/api/company/branding"), owner, "{\"brandColor\":\"red\"}").andExpect(status().isBadRequest());
        call(put("/api/company/branding"), owner, colors).andExpect(status().isOk())
                .andExpect(jsonPath("$.brandColor").value("#1d4ed8"))
                .andExpect(jsonPath("$.headerColorDark").value("#000000"))
                .andExpect(jsonPath("$.brandColorDark").isEmpty());

        // Logo: solo PNG/JPG/WebP reales y hasta 512 KB; nunca SVG
        call(put("/api/company/branding/logo").contentType("image/png").content("<svg onload=alert(1)>".getBytes()), owner, null)
                .andExpect(status().isBadRequest());
        call(put("/api/company/branding/logo").contentType("image/png").content(new byte[600 * 1024]), owner, null)
                .andExpect(status().isBadRequest());
        call(put("/api/company/branding/logo").contentType("image/png").content(PNG), manager, null).andExpect(status().isForbidden());
        call(put("/api/company/branding/logo").contentType("image/png").content(PNG), owner, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.hasLogo").value(true)).andExpect(jsonPath("$.logoVersion").value(1));

        // Todos los miembros la ven (también el logo)
        call(get("/api/company/branding"), manager, null).andExpect(jsonPath("$.headerColor").value("#0f172a"));
        byte[] logo = call(get("/api/company/branding/logo"), manager, null).andExpect(status().isOk())
                .andExpect(content().contentType("image/png")).andReturn().getResponse().getContentAsByteArray();
        assertThat(logo).isEqualTo(PNG);
        call(get("/api/company/branding/logo"), null, null).andExpect(status().isUnauthorized());

        // Quitar el logo y volver a los colores de la app
        call(delete("/api/company/branding/logo"), owner, null).andExpect(jsonPath("$.hasLogo").value(false));
        call(put("/api/company/branding"), owner, "{}").andExpect(jsonPath("$.headerColor").isEmpty());

        // Queda en el historial de la empresa
        long companyId = body(call(get("/api/company"), owner, null)).get("id").asLong();
        assertThat(db.queryForList("select action from audit_logs where company_id = ?", String.class, companyId)).contains("COMPANY_BRANDING_UPDATED", "COMPANY_LOGO_UPDATED", "COMPANY_LOGO_REMOVED");
    }
}
