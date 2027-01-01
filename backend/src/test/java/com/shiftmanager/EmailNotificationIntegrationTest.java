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
@SpringBootTest(properties = {"app.mail-limits.invites-per-company-day=4", "app.mail-limits.notices-per-person-day=5"})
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

    String mgr, mgrEmail, ana, anaEmail, beto, betoEmail, company;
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
        String shared = c.get("invitation").get("inviteUrl").asString();
        assertThat(mailsTo(mail, 1)).singleElement().satisfies(m -> {
            assertThat(m.subject()).isEqualTo("Invitación de " + company + " a Shift Manager");
            assertThat(m.text()).contains("Hola " + first, "Eva Encargada te invitó").doesNotContain(shared); // el del correo es otro
        });
        String url = link(mailsTo(mail, 1).getFirst(), "invite");
        String token = body(call(post("/api/invitations/" + url.substring(url.lastIndexOf('/') + 1) + "/accept"), null,
                "{\"password\":\"empleado123\"}")).get("accessToken").asString();
        return new String[]{token, c.get("employee").get("id").asString(), mail};
    }

    private static String link(Sent m, String page) {
        var x = java.util.regex.Pattern.compile("\\S+/" + page + "/[A-Za-z0-9_-]+").matcher(m.text());
        assertThat(x.find()).isTrue();
        return x.group();
    }

    private static String token(String url) { return url.substring(url.lastIndexOf('/') + 1); }

    private String register(String name, String mail) throws Exception {
        return body(call(post("/api/auth/register"), null, """
            {"companyName":"%s","timeZone":"America/Argentina/Buenos_Aires","firstName":"Eva","lastName":"Encargada",
             "email":"%s","password":"secreta123"}""".formatted(name, mail)).andExpect(status().isCreated())).get("accessToken").asString();
    }

    private void confirm(String mail) throws Exception {
        call(post("/api/auth/verify-email/" + token(link(mailsTo(mail, 1).getFirst(), "verify"))), null, null).andExpect(status().isNoContent());
    }

    private String invite(String who, String mail) throws Exception {
        return body(call(post("/api/employees"), who, "{\"firstName\":\"Zoe\",\"lastName\":\"T\",\"email\":\"%s\"}".formatted(mail))
                .andExpect(status().isCreated())).get("invitation").toString();
    }

    @Test
    void invitationsAreNotEmailedUntilTheOwnerConfirmsTheirAddress() throws Exception {
        String mail = email("nueva"), zoe = email("zoe"), yan = email("yan");
        String who = register("Nueva", mail);
        call(get("/api/me"), who, null).andExpect(jsonPath("$.verifyEmail").value(true));
        Sent verify = mailsTo(mail, 1).getFirst();
        assertThat(verify.text()).doesNotContain("Eva"); // el nombre lo escribió alguien que puede no ser quien lo recibe
        String shared = json.readTree(invite(who, zoe)).get("inviteUrl").asString();
        assertThat(invite(who, email("otra"))).contains("\"emailed\":false", "OWNER_UNVERIFIED");
        call(post("/api/account/verify-email"), who, null).andExpect(jsonPath("$.sent").value(false)); // recién se mandó

        call(post("/api/auth/verify-email/inventado"), null, null).andExpect(status().isNotFound());
        confirm(mail);
        call(get("/api/me"), who, null).andExpect(jsonPath("$.verifyEmail").value(false));
        assertThat(invite(who, yan)).contains("\"emailed\":true");
        assertThat(mailsTo(yan, 1)).hasSize(1);

        // Aceptar con el enlace compartido a mano no prueba el correo: recibe el pedido de confirmarlo y ningún aviso hasta hacerlo
        String zoeT = body(call(post("/api/invitations/" + token(shared) + "/accept"), null, "{\"password\":\"empleado123\"}"))
                .get("accessToken").asString();
        assertThat(mailsTo(zoe, 1)).singleElement().satisfies(m -> assertThat(m.subject()).startsWith("Confirmá tu correo"));
        call(get("/api/me"), zoeT, null).andExpect(jsonPath("$.verifyEmail").value(true));
        confirm(zoe);
        call(get("/api/me"), zoeT, null).andExpect(jsonPath("$.verifyEmail").value(false));
        call(get("/api/me"), ana, null).andExpect(jsonPath("$.verifyEmail").value(false)); // aceptó con el enlace del correo
    }

    @Test
    void emailsToUnconfirmedAddressesHaveDailyLimits() throws Exception {
        // Tope por empresa (4 en esta clase; Ana y Beto ya usaron 2), aunque lleguen a la vez
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(4)) {
            var all = new java.util.ArrayList<java.util.concurrent.Future<String>>();
            for (int i = 0; i < 5; i++) all.add(pool.submit(() -> invite(mgr, email("lote"))));
            int sent = 0, limited = 0;
            for (var f : all) { if (f.get().contains("\"emailed\":true")) sent++; else if (f.get().contains("DAILY_LIMIT")) limited++; }
            assertThat(sent).isEqualTo(2);
            assertThat(limited).isEqualTo(3);
        }
        // Tope por dirección, aunque la inviten empresas distintas
        String victim = email("victima");
        for (int i = 0; i < 4; i++) {
            String mail = email("emp" + i), who = register("Empresa " + i, mail);
            confirm(mail);
            assertThat(invite(who, victim)).contains(i < 3 ? "\"emailed\":true" : "DAILY_LIMIT");
        }
    }

    @BeforeEach
    void setUp() throws Exception {
        company = "Correo " + UUID.randomUUID().toString().substring(0, 6);
        mgrEmail = email("mgr");
        mgr = register(company, mgrEmail);
        confirm(mgrEmail);
        String[] a = hire("Ana"), b = hire("Beto");
        ana = a[0]; anaId = Long.parseLong(a[1]); anaEmail = a[2];
        beto = b[0]; betoId = Long.parseLong(b[1]); betoEmail = b[2];
        schedule = body(call(post("/api/schedules"), mgr, "{\"year\":%d,\"month\":%d}".formatted(prev.getYear(), prev.getMonthValue())))
                .get("schedule").get("id").asLong();
    }

    /** Un correo mal escrito se corrige mientras nadie lo confirmó, con la contraseña. */
    @Test
    void ownerFixesMistypedEmailBeforeConfirmingIt() throws Exception {
        String wrong = email("mal"), right = email("bien"), body = "{\"email\":\"%s\",\"password\":\"%s\"}";
        String who = register("Mal escrito", wrong);
        String oldLink = token(link(mailsTo(wrong, 1).getFirst(), "verify"));
        call(get("/api/account"), who, null).andExpect(jsonPath("$.emailEditable").value(true));
        call(post("/api/account/email"), who, body.formatted(right, "otra-clave")).andExpect(status().isBadRequest());
        call(post("/api/account/email"), who, body.formatted("no-es-correo", "secreta123")).andExpect(status().isBadRequest());
        call(post("/api/account/email"), who, body.formatted(anaEmail, "secreta123")).andExpect(status().isConflict());

        JsonNode session = body(call(post("/api/account/email"), who, body.formatted(right, "secreta123")).andExpect(status().isOk()));
        assertThat(session.get("me").get("email").asString()).isEqualTo(right);
        call(post("/api/auth/verify-email/" + oldLink), null, null).andExpect(status().isNotFound());
        call(post("/api/auth/login"), null, body.formatted(wrong, "secreta123")).andExpect(status().isUnauthorized());
        call(post("/api/auth/login"), null, body.formatted(right, "secreta123")).andExpect(status().isOk());
        confirm(right);
        // Confirmado ya no se cambia
        call(get("/api/account"), who, null).andExpect(jsonPath("$.emailEditable").value(false));
        call(post("/api/account/email"), who, body.formatted(email("x"), "secreta123")).andExpect(status().isConflict());
    }

    @Test
    void emailCorrectionsPerDayAreLimited() throws Exception {
        String who = register("Cambios", email("c"));
        for (int i = 0; i < 4; i++) {
            call(post("/api/account/email"), who, "{\"email\":\"%s\",\"password\":\"secreta123\"}".formatted(email("c" + i)))
                    .andExpect(i < 3 ? status().isOk() : status().isConflict());
        }
    }

    /** El encargado corrige el correo de un invitado; si el anterior era la cuenta de otra persona, esa cuenta no se toca. */
    @Test
    void invitedEmployeeEmailCanBeFixed() throws Exception {
        String wrong = email("zoe-mal"), right = email("zoe");
        JsonNode c = body(call(post("/api/employees"), mgr, "{\"firstName\":\"Zoe\",\"lastName\":\"T\",\"email\":\"%s\"}".formatted(wrong)));
        String id = c.get("employee").get("id").asString(), old = token(c.get("invitation").get("inviteUrl").asString());
        String path = "/api/employees/" + id + "/email", body = "{\"email\":\"%s\"}";
        call(put(path), ana, body.formatted(right)).andExpect(status().isForbidden());
        call(put(path), mgr, body.formatted(anaEmail)).andExpect(status().isConflict()); // ya está en la empresa
        String fresh = token(body(call(put(path), mgr, body.formatted(right)).andExpect(status().isOk())
                .andExpect(jsonPath("$.emailed").value(true))).get("inviteUrl").asString());
        assertThat(mailsTo(right, 1)).hasSize(1);
        call(get("/api/invitations/" + old), null, null).andExpect(status().is4xxClientError());
        call(get("/api/employees/" + id), mgr, null).andExpect(jsonPath("$.email").value(right));

        // Había quedado con el correo de una persona ajena que ya tiene cuenta
        String stranger = email("ajena");
        String strangerT = register("Ajena", stranger), last = email("zoe2");
        call(put(path), mgr, body.formatted(stranger)).andExpect(status().isOk());
        call(get("/api/invitations/" + fresh), null, null).andExpect(status().is4xxClientError());
        fresh = token(body(call(put(path), mgr, body.formatted(last)).andExpect(status().isOk())).get("inviteUrl").asString());
        call(get("/api/me"), strangerT, null).andExpect(jsonPath("$.email").value(stranger)).andExpect(jsonPath("$.companies.length()").value(1));
        call(post("/api/invitations/" + fresh + "/accept"), null, "{\"password\":\"empleado123\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.me.email").value(last));
        call(put(path), mgr, body.formatted(email("tarde"))).andExpect(status().isConflict()); // ya aceptó
    }

    /** Repetir una acción no llena la casilla de nadie: pasado el tope, los avisos quedan solo en la app. */
    @Test
    void noticesByEmailHaveADailyLimitPerPerson() throws Exception {
        LocalDate day = LocalDate.now(ZONE).plusDays(5);
        for (int i = 0; i < 8; i++) {
            String id = body(call(post("/api/absences/report"), beto, "{\"kind\":\"SICK\",\"startsOn\":\"%s\",\"endsOn\":\"%s\"}".formatted(day, day))
                    .andExpect(status().isCreated())).get("id").asString();
            call(post("/api/absences/" + id + "/cancel"), beto, null).andExpect(status().isOk());
        }
        List<Sent> got = mailsTo(mgrEmail, 6); // confirmar el correo + 5 avisos
        Thread.sleep(300);
        assertThat(mailsTo(mgrEmail, 6)).hasSize(6);
        assertThat(got.getLast().text()).contains("no te mandamos más avisos por correo");
        assertThat(got.get(4).text()).doesNotContain("no te mandamos más");
        assertThat(body(call(get("/api/notifications/unread-count"), mgr, null)).get("count").asInt()).isGreaterThanOrEqualTo(8);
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
        shift(betoId, 3, "06:00", "14:00");
        call(post("/api/schedules/" + schedule + "/publish"), mgr, "{}").andExpect(status().isOk());
        // Beto no va el 3 pero conserva el turno: no se le recuerda
        call(post("/api/absences"), mgr, "{\"membershipId\":%d,\"kind\":\"SICK\",\"startsOn\":\"%s\",\"endsOn\":\"%s\"}"
                .formatted(betoId, prev.atDay(3), prev.atDay(3))).andExpect(status().isCreated());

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
