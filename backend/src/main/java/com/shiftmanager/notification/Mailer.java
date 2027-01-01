package com.shiftmanager.notification;

import jakarta.annotation.PreDestroy;
import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Envío de correos por SMTP, en segundo plano para no demorar las respuestas. Si el servidor no tiene MAIL_HOST
 * configurado queda desactivado: la app sigue funcionando solo con las notificaciones internas.
 */
@Service
public class Mailer {
    private static final Logger log = LoggerFactory.getLogger(Mailer.class);

    public record Mail(String to, String subject, String text, String html) {}

    private final JavaMailSender sender;
    private final String from;
    private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "mailer");
        t.setDaemon(true);
        return t;
    });

    public Mailer(ObjectProvider<JavaMailSender> provider, NotificationProperties props) {
        JavaMailSender s = provider.getIfAvailable();
        String host = s instanceof JavaMailSenderImpl impl ? impl.getHost() : null;
        this.sender = s != null && (!(s instanceof JavaMailSenderImpl) || StringUtils.hasText(host)) ? s : null;
        String user = s instanceof JavaMailSenderImpl impl ? impl.getUsername() : null;
        this.from = StringUtils.hasText(props.mailFrom()) ? props.mailFrom() : StringUtils.hasText(user) ? user : null;
        log.info(sender == null ? "Correo desactivado (sin MAIL_HOST): solo notificaciones internas."
                : "Correo activado vía {}", host);
    }

    public boolean enabled() {
        return sender != null;
    }

    public void sendAsync(Mail m) {
        if (!enabled() || !StringUtils.hasText(m.to())) return;
        executor.submit(() -> send(m));
    }

    /** Arma y manda en el mismo hilo, de a uno y en orden (para contar contra un tope sin demorar la respuesta). */
    void runAsync(Runnable job) {
        if (!enabled()) return;
        executor.submit(() -> {
            try { job.run(); } catch (RuntimeException e) { log.warn("No se pudieron preparar los correos de un aviso", e); }
        });
    }

    void send(Mail m) {
        try {
            MimeMessage msg = sender.createMimeMessage();
            MimeMessageHelper h = new MimeMessageHelper(msg, true, "UTF-8");
            h.setTo(m.to());
            if (from != null) h.setFrom(from);
            h.setSubject(m.subject());
            h.setText(m.text(), m.html());
            sender.send(msg);
        } catch (Exception e) {
            log.warn("No se pudo enviar el correo «{}» a {}: {}", m.subject(), m.to(), e.getMessage());
        }
    }

    @PreDestroy
    void shutdown() {
        executor.shutdown();
    }
}
