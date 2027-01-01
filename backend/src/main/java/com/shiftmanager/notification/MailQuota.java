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

    public MailQuota(JdbcTemplate db, @Value("${app.mail-limits.invites-per-company-day:50}") int perCompany,
                     @Value("${app.mail-limits.per-kind-day:200}") int perKind) {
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

    private static String hash(String email) {
        try {
            byte[] bytes = email.trim().toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8);
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
