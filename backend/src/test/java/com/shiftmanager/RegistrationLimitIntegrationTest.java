package com.shiftmanager;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import java.util.ArrayList;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** Tope de empresas nuevas por hora, también con una ráfaga. */
@SpringBootTest(properties = "app.security.register-max-per-hour=3")
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
class RegistrationLimitIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;

    private int register() throws Exception {
        return mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content("""
                {"companyName":"X","timeZone":"America/Argentina/Buenos_Aires","firstName":"A","lastName":"B",
                 "email":"%s@test.com","password":"secreta123"}""".formatted(UUID.randomUUID()))).andReturn().getResponse().getStatus();
    }

    @Test
    void onlyAFewCompaniesPerHour() throws Exception {
        db.update("update companies set created_at = now() - interval '2 hours'"); // la base puede traer las de otros tests
        int created = 0, limited = 0;
        try (var pool = Executors.newFixedThreadPool(6)) {
            var all = new ArrayList<Future<Integer>>();
            for (int i = 0; i < 6; i++) all.add(pool.submit(this::register));
            for (var f : all) { if (f.get() == 201) created++; else if (f.get() == 429) limited++; }
        }
        assertThat(created).isEqualTo(3);
        assertThat(limited).isEqualTo(3);
        db.update("update companies set created_at = now() - interval '2 hours'");
        assertThat(register()).isEqualTo(201);
    }
}
