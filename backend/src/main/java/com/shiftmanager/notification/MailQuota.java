package com.shiftmanager.notification;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;

/**
 * Topes de los correos que salen hacia direcciones que nadie confirmó (invitaciones, confirmar el correo, restablecer la
 * contraseña): sin esto, cualquiera que registre una empresa podría usar la app para mandar spam. Cuenta las últimas 24 h.
 */
@Service
public class MailQuota {
    /** Cuántos por día a una misma dirección. */
    public enum Kind {
        INVITATION(3), VERIFICATION(3), PASSWORD_RESET(5);
        final int perRecipient;
        Kind(int perRecipient) { this.perRecipient = perRecipient; }
    }

    private static final long LOCK = 7_260_001;

    private final JdbcTemplate db;
    private final int perCompany;
    private final int perKind;
    private final int noticesPerPerson;

    public MailQuota(JdbcTemplate db, @Value("${app.mail-limits.invites-per-company-day:50}") int perCompany,
                     @Value("${app.mail-limits.per-kind-day:200}") int perKind,
                     @Value("${app.mail-limits.notices-per-person-day:20}") int noticesPerPerson) {
        this.noticesPerPerson = noticesPerPerson;
        this.db = db;
        this.perCompany = perCompany;
        this.perKind = perKind;
    }

    /** ¿Se puede mandar otro? Si se puede, queda contado (en la transacción de quien llama; de a uno, para que una ráfaga no pase). */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean take(Kind kind, Long companyId, String email) {
        db.query("select pg_advisory_xact_lock(?)", rs -> {}, LOCK);
        String recipient = hash(email);
        int[] used = db.queryForObject("""
                select count(*), count(*) filter (where recipient_hash = ?), count(*) filter (where company_id = ?)
                from mail_log where kind = ? and created_at > now() - interval '1 day'
                """, (rs, i) -> new int[]{rs.getInt(1), rs.getInt(2), rs.getInt(3)}, recipient, companyId, kind.name());
        if (used[0] >= perKind || used[1] >= kind.perRecipient || (companyId != null && used[2] >= perCompany)) return false;
        db.update("delete from mail_log where created_at < now() - interval '2 days'");
        db.update("insert into mail_log (kind, company_id, recipient_hash) values (?, ?, ?)", kind.name(), companyId, recipient);
        return true;
    }

    /** NONE: llegó al tope del día. LAST: es el último, conviene avisarle que el resto queda en la app. */
    public enum Notice { NONE, OK, LAST }

    /**
     * Copia por correo de un aviso de la app: alguien que repite una acción (avisar y retirar una ausencia) no puede
     * llenar la casilla de los demás ni agotar el servicio de correo. 0 = sin tope.
     */
    @Transactional
    public Notice takeNotice(String email) {
        if (noticesPerPerson <= 0) return Notice.OK;
        String recipient = hash(email);
        int used = db.queryForObject("""
                select count(*) from mail_log where kind = 'NOTICE' and recipient_hash = ? and created_at > now() - interval '1 day'
                """, Integer.class, recipient);
        if (used >= noticesPerPerson) return Notice.NONE;
        db.update("delete from mail_log where created_at < now() - interval '2 days'");
        db.update("insert into mail_log (kind, recipient_hash) values ('NOTICE', ?)", recipient);
        return used + 1 == noticesPerPerson ? Notice.LAST : Notice.OK;
    }

    private static String hash(String email) {
        try {
            byte[] bytes = email.trim().toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8);
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
