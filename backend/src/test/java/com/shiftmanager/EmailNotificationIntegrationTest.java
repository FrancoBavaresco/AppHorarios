package com.shiftmanager;

import com.shiftmanager.notification.ShiftReminderService;
import jakarta.mail.Multipart;
import jakarta.mail.Part;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.*;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Notificaciones por correo: invitaciones, copia de las notificaciones de la app, preferencia y recordatorios. */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfig.class, EmailNotificationIntegrationTest.MailConfig.class})
class EmailNotificationIntegrationTest {
    static final ZoneId ZONE = ZoneId.of("America/Argentina/Buenos_Aires");

    /** SMTP falso: guarda los mensajes en lugar de enviarlos. */
    static class RecordingMailSender extends JavaMailSenderImpl {
        final List<MimeMessage> sent = new CopyOnWriteArrayList<>();

        RecordingMailSender() {
            setHost("smtp.test");
            setUsername("avisos@test.com");
        }

        @Override
        protected void doSend(MimeMessage[] messages, Object[] originals) {
            for (MimeMessage m : messages) {
                try { m.saveChanges(); } catch (Exception e) { throw new IllegalStateException(e); } // como Transport.send
                sent.add(m);
            }
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class MailConfig {
        @Bean RecordingMailSender mailSender() { return new RecordingMailSender(); }
    }

    record Sent(String to, String subject, String text) {}

    @Autowired MockMvc mvc;
    @Autowired JsonMapper json;
    @Autowired RecordingMailSender mail;
    @Autowired ShiftReminderService reminders;

    String mgr, ana, anaEmail, beto, betoEmail, company;
    long anaId, betoId, schedule;
    YearMonth prev = YearMonth.now(ZONE).minusMonths(1);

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

    private static String plain(Part p) throws Exception {
        if (p.isMimeType("text/plain")) return (String) p.getContent();
        if (p.getContent() instanceof Multipart mp) {
            for (int i = 0; i < mp.getCount(); i++) {
                String t = plain(mp.getBodyPart(i));
                if (t != null) return t;
            }
        }
        return null;
    }

    /** Espera (el envío es en segundo plano) los correos a una dirección. */
    private List<Sent> mailsTo(String to, int atLeast) throws Exception {
        for (int i = 0; i < 50; i++) {
            List<Sent> out = new java.util.ArrayList<>();
            for (MimeMessage m : mail.sent) {
                if (m.getAllRecipients()[0].toString().equals(to)) out.add(new Sent(to, m.getSubject(), plain(m)));
            }
            if (out.size() >= atLeast) return out;
            Thread.sleep(100);
        }
        return List.of();
    }

    private String[] hire(String first) throws Exception {
        String mail = email(first.toLowerCase());
        JsonNode c = body(call(post("/api/employees"), mgr, """
            {"firstName":"%s","lastName":"Test","email":"%s","work":{"weeklyHours":40}}""".formatted(first, mail))
                .andExpect(jsonPath("$.invitation.emailed").value(true)));
        String url = c.get("invitation").get("inviteUrl").asString();
        assertThat(mailsTo(mail, 1)).singleElement().satisfies(m -> {
            assertThat(m.subject()).isEqualTo("Invitación de " + company + " a Shift Manager");
            assertThat(m.text()).contains("Hola " + first, "Eva Encargada te invitó", url);
        });
        String token = body(call(post("/api/invitations/" + url.substring(url.lastIndexOf('/') + 1) + "/accept"), null,
                "{\"password\":\"empleado123\"}")).get("accessToken").asString();
        return new String[]{token, c.get("employee").get("id").asString(), mail};
    }

    @BeforeEach
    void setUp() throws Exception {
        company = "Correo " + UUID.randomUUID().toString().substring(0, 6);
        mgr = body(call(post("/api/auth/register"), null, """
            {"companyName":"%s","timeZone":"America/Argentina/Buenos_Aires","firstName":"Eva","lastName":"Encargada",
             "email":"%s","password":"secreta123"}""".formatted(company, email("mgr")))).get("accessToken").asString();
        String[] a = hire("Ana"), b = hire("Beto");
        ana = a[0]; anaId = Long.parseLong(a[1]); anaEmail = a[2];
        beto = b[0]; betoId = Long.parseLong(b[1]); betoEmail = b[2];
        schedule = body(call(post("/api/schedules"), mgr, "{\"year\":%d,\"month\":%d}".formatted(prev.getYear(), prev.getMonthValue())))
                .get("schedule").get("id").asLong();
    }

    private long shift(long member, int day, String from, String to) throws Exception {
        return body(call(post("/api/schedules/" + schedule + "/shifts"), mgr,
                "{\"membershipId\":%d,\"workDate\":\"%s\",\"startTime\":\"%s\",\"endTime\":\"%s\"}".formatted(member, prev.atDay(day), from, to))
                .andExpect(status().isCreated())).get("id").asLong();
    }

    @Test
    void appNotificationsAreAlsoEmailedToWhoeverWantsThem() throws Exception {
        call(get("/api/notifications/preferences"), beto, null).andExpect(jsonPath("$.emailNotifications").value(true))
                .andExpect(jsonPath("$.mailEnabled").value(true));
        call(put("/api/notifications/preferences"), beto, "{\"emailNotifications\":false}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.emailNotifications").value(false));

        shift(anaId, 3, "06:00", "14:00");
        shift(betoId, 3, "14:00", "22:00");
        call(post("/api/schedules/" + schedule + "/publish"), mgr, "{}").andExpect(status().isOk());

        assertThat(mailsTo(anaEmail, 2)).anySatisfy(m -> {
            assertThat(m.subject()).startsWith("[" + company + "] ");
            assertThat(m.text()).contains("Hola Ana", "/my-schedule", "desactivarlos desde la campana");
        });
        // Beto lo ve en la app, pero no por correo
        assertThat(body(call(get("/api/notifications"), beto, null)).toString()).contains("SCHEDULE_PUBLISHED");
        Thread.sleep(300);
        assertThat(mailsTo(betoEmail, 2)).isEmpty();
        assertThat(mailsTo(betoEmail, 1)).hasSize(1); // solo la invitación
    }

    @Test
    void shiftRemindersAreSentOnceBeforeTheShiftAndAgainIfItChanges() throws Exception {
        long s = shift(anaId, 3, "06:00", "14:00");
        shift(betoId, 4, "06:00", "14:00");
        call(post("/api/schedules/" + schedule + "/publish"), mgr, "{}").andExpect(status().isOk());

        Instant evening = prev.atDay(2).atTime(20, 0).atZone(ZONE).toInstant();
        int sent = reminders.sendDue(evening);
        assertThat(sent).isGreaterThanOrEqualTo(1);
        assertThat(body(call(get("/api/notifications"), ana, null)).toString()).contains("SHIFT_REMINDER", "Recordatorio: tenés turno mañana");
        assertThat(body(call(get("/api/notifications"), beto, null)).toString()).doesNotContain("SHIFT_REMINDER"); // el suyo es pasado mañana
        assertThat(mailsTo(anaEmail, 3)).anySatisfy(m -> assertThat(m.text()).contains("Empieza mañana a las 06:00", "Sucursal principal"));

        assertThat(reminders.sendDue(evening.plusSeconds(300))).isZero(); // ya avisado
        // Si el turno cambia, se vuelve a avisar
        call(put("/api/schedules/" + schedule + "/shifts/" + s), mgr,
                "{\"membershipId\":%d,\"workDate\":\"%s\",\"startTime\":\"07:00\",\"endTime\":\"15:00\"}".formatted(anaId, prev.atDay(3)))
                .andExpect(status().isOk());
        assertThat(reminders.sendDue(evening.plusSeconds(600))).isEqualTo(1);
    }
}
