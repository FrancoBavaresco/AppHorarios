package com.shiftmanager.scheduling;

import com.shiftmanager.TestcontainersConfig;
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

import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Feriados: sin conexión (app.holidays.fetch=false en tests) usa el respaldo calculado; lo guardado tiene prioridad. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
class HolidaysIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired JsonMapper json;
    @Autowired JdbcTemplate db;

    private String token() throws Exception {
        String s = UUID.randomUUID().toString().substring(0, 6);
        String body = mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content("""
                {"companyName":"Feriados %s","timeZone":"America/Argentina/Buenos_Aires","firstName":"Ana","lastName":"Dueña",
                 "email":"feriados-%s@test.com","password":"secreta123"}""".formatted(s, s)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return json.readTree(body).get("accessToken").asString();
    }

    private JsonNode holidays(String token, String from, String to) throws Exception {
        return json.readTree(mvc.perform(get("/api/holidays").param("from", from).param("to", to)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private static String nameOn(JsonNode list, String date) {
        for (JsonNode h : list) if (h.get("date").asString().equals(date)) return h.get("name").asString();
        return null;
    }

    @Test
    void easterBasedDates() {
        assertThat(HolidayService.easter(2024)).isEqualTo(LocalDate.of(2024, 3, 31));
        assertThat(HolidayService.easter(2026)).isEqualTo(LocalDate.of(2026, 4, 5));
        assertThat(HolidayService.easter(2027)).isEqualTo(LocalDate.of(2027, 3, 28));
    }

    @Test
    void listsHolidaysInRangeWithFallbackAndStoredData() throws Exception {
        mvc.perform(get("/api/holidays").param("from", "2027-01-01").param("to", "2027-12-31")).andExpect(status().isUnauthorized());
        String token = token();

        JsonNode y2027 = holidays(token, "2027-01-01", "2027-12-31");
        assertThat(nameOn(y2027, "2027-07-09")).isEqualTo("Día de la Independencia");
        assertThat(nameOn(y2027, "2027-02-08")).isEqualTo("Carnaval");
        assertThat(nameOn(y2027, "2027-02-09")).isEqualTo("Carnaval");
        assertThat(nameOn(y2027, "2027-03-26")).isEqualTo("Viernes Santo");

        // Solo el rango pedido, aunque cruce de año
        JsonNode cross = holidays(token, "2027-12-20", "2028-01-05");
        assertThat(cross).hasSize(2);
        assertThat(nameOn(cross, "2027-12-25")).isEqualTo("Navidad");
        assertThat(nameOn(cross, "2028-01-01")).isEqualTo("Año nuevo");

        // Lo guardado (bajado del calendario oficial) reemplaza al respaldo de ese año: puentes y trasladables incluidos
        db.update("insert into holidays (country, day, name, kind) values ('AR', '2031-07-11', 'Puente turístico no laborable', 'puente') on conflict do nothing");
        JsonNode y2031 = holidays(token, "2031-07-01", "2031-07-31");
        assertThat(y2031).hasSize(1);
        assertThat(nameOn(y2031, "2031-07-11")).isEqualTo("Puente turístico no laborable");

        mvc.perform(get("/api/holidays").param("from", "2027-05-01").param("to", "2027-01-01")
                .header("Authorization", "Bearer " + token)).andExpect(status().isBadRequest());
        mvc.perform(get("/api/holidays").param("from", "2027-01-01").param("to", "2029-01-01")
                .header("Authorization", "Bearer " + token)).andExpect(status().isBadRequest());
    }
}
