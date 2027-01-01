package com.shiftmanager.notification;

import org.springframework.web.util.HtmlUtils;

/** Textos de los correos: versión de texto plano y HTML simple con un botón al enlace. */
final class MailTemplates {
    private MailTemplates() {}

    static Mailer.Mail notification(String to, String firstName, String companyName, String title, String body,
                                    String link) {
        String footer = "Recibís este correo porque tenés activados los avisos por correo en " + companyName
                + ". Podés desactivarlos desde la campana de notificaciones de Shift Manager.";
        String text = "Hola " + firstName + ",\n\n" + title + "\n" + (body == null ? "" : body + "\n")
                + "\nAbrir Shift Manager: " + link + "\n\n—\n" + footer + "\n";
        String html = layout(firstName, "<p style=\"margin:0 0 4px;font-weight:600\">" + esc(title) + "</p>"
                + (body == null ? "" : "<p style=\"margin:0;color:#334155\">" + esc(body) + "</p>"), "Abrir Shift Manager", link, footer);
        return new Mailer.Mail(to, "[" + companyName + "] " + title, text, html);
    }

    static Mailer.Mail invitation(String to, String firstName, String companyName, String inviterName, String url,
                                  String expires) {
        String intro = inviterName + " te invitó a usar Shift Manager en " + companyName
                + " para consultar tus horarios, pedir intercambios y fichar.";
        String text = "Hola " + firstName + ",\n\n" + intro + "\n\nAceptá la invitación desde este enlace (vence el " + expires + "):\n"
                + url + "\n\nSi no esperabas esta invitación, ignorá este correo.\n";
        String html = layout(firstName, "<p style=\"margin:0\">" + esc(intro) + "</p>"
                        + "<p style=\"margin:8px 0 0;color:#64748b;font-size:13px\">El enlace vence el " + esc(expires) + ".</p>",
                "Aceptar la invitación", url, "Si no esperabas esta invitación, ignorá este correo.");
        return new Mailer.Mail(to, "Invitación de " + companyName + " a Shift Manager", text, html);
    }

    static Mailer.Mail passwordReset(String to, String firstName, String url, long minutes) {
        String intro = "Pediste ayuda para entrar a Shift Manager. Elegí una contraseña nueva desde este enlace; vence en "
                + minutes + " minutos y sirve una sola vez.";
        String footer = "Si no pediste esto, ignorá este correo: tu contraseña actual sigue funcionando.";
        String text = hello(firstName) + "\n\n" + intro + "\n\n" + url + "\n\n" + footer + "\n";
        String html = layout(firstName, "<p style=\"margin:0\">" + esc(intro) + "</p>", "Elegir contraseña nueva", url, footer);
        return new Mailer.Mail(to, "Restablecer tu contraseña de Shift Manager", text, html);
    }

    /** Sin el nombre: lo escribió quien se registró, que puede no ser el dueño del correo. */
    static Mailer.Mail verifyEmail(String to, String url) {
        String intro = "Alguien creó una cuenta de Shift Manager con este correo. Si fuiste vos, confirmalo desde este enlace; vence en 3 días.";
        String footer = "Si no fuiste vos, no toques el enlace e ignorá este correo: no vas a recibir avisos.";
        String text = hello(null) + "\n\n" + intro + "\n\n" + url + "\n\n" + footer + "\n";
        String html = layout(null, "<p style=\"margin:0\">" + esc(intro) + "</p>", "Confirmar mi correo", url, footer);
        return new Mailer.Mail(to, "Confirmá tu correo en Shift Manager", text, html);
    }

    private static String hello(String firstName) { return firstName == null ? "Hola," : "Hola " + firstName + ","; }

    private static String layout(String firstName, String content, String button, String link, String footer) {
        return "<div style=\"font-family:Arial,Helvetica,sans-serif;max-width:520px;margin:0 auto;color:#0f172a;font-size:15px\">"
                + "<p style=\"color:#4f46e5;font-weight:700;letter-spacing:.5px;font-size:12px\">SHIFT MANAGER</p>"
                + "<p>" + esc(hello(firstName)) + "</p>" + content
                + "<p style=\"margin:24px 0\"><a href=\"" + esc(link) + "\" style=\"background:#4f46e5;color:#fff;text-decoration:none;"
                + "padding:10px 18px;border-radius:8px;font-weight:600;display:inline-block\">" + esc(button) + "</a></p>"
                + "<p style=\"color:#94a3b8;font-size:12px;border-top:1px solid #e2e8f0;padding-top:12px\">" + esc(footer) + "</p></div>";
    }

    private static String esc(String s) {
        return HtmlUtils.htmlEscape(s == null ? "" : s, "UTF-8");
    }
}
