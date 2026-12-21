package com.shiftmanager.company;

import com.shiftmanager.audit.AuditService;
import com.shiftmanager.common.error.ForbiddenException;
import com.shiftmanager.common.error.InvalidRequestException;
import com.shiftmanager.common.error.NotFoundException;
import com.shiftmanager.common.security.CurrentUser;
import jakarta.validation.constraints.Pattern;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Apariencia de la empresa: colores (principal, encabezado y fondo, para modo claro y oscuro) y logo del encabezado.
 * La ven todos los miembros; solo el dueño la cambia. Un color nulo usa el de la app.
 */
@Service
public class BrandingService {
    static final String HEX = "^#[0-9a-fA-F]{6}$";
    static final int MAX_LOGO_BYTES = 512 * 1024;

    public record Branding(String brandColor, String brandColorDark, String headerColor, String headerColorDark,
                           String backgroundColor, String backgroundColorDark, boolean hasLogo, int logoVersion) {}

    public record UpdateBranding(@Pattern(regexp = HEX) String brandColor, @Pattern(regexp = HEX) String brandColorDark,
                                 @Pattern(regexp = HEX) String headerColor, @Pattern(regexp = HEX) String headerColorDark,
                                 @Pattern(regexp = HEX) String backgroundColor, @Pattern(regexp = HEX) String backgroundColorDark) {}

    public record Logo(byte[] bytes, String type, int version) {}

    private static final Branding EMPTY = new Branding(null, null, null, null, null, null, false, 0);

    private final JdbcTemplate db;
    private final AuditService audit;

    public BrandingService(JdbcTemplate db, AuditService audit) {
        this.db = db;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public Branding get(CurrentUser cu) {
        return db.query("""
                select brand_color, brand_color_dark, header_color, header_color_dark, background_color, background_color_dark,
                       logo is not null, logo_version
                from company_branding where company_id = ?""",
                (rs, i) -> new Branding(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4),
                        rs.getString(5), rs.getString(6), rs.getBoolean(7), rs.getInt(8)), cu.companyId())
                .stream().findFirst().orElse(EMPTY);
    }

    @Transactional
    public Branding update(CurrentUser cu, UpdateBranding req) {
        checkOwner(cu);
        ensureRow(cu.companyId());
        db.update("""
                update company_branding set brand_color = ?, brand_color_dark = ?, header_color = ?, header_color_dark = ?,
                       background_color = ?, background_color_dark = ?, updated_at = now()
                where company_id = ?""",
                lower(req.brandColor()), lower(req.brandColorDark()), lower(req.headerColor()), lower(req.headerColorDark()),
                lower(req.backgroundColor()), lower(req.backgroundColorDark()), cu.companyId());
        Map<String, Object> details = new LinkedHashMap<>();
        for (var e : List.of(Map.entry("brandColor", nz(req.brandColor())), Map.entry("brandColorDark", nz(req.brandColorDark())),
                Map.entry("headerColor", nz(req.headerColor())), Map.entry("headerColorDark", nz(req.headerColorDark())),
                Map.entry("backgroundColor", nz(req.backgroundColor())), Map.entry("backgroundColorDark", nz(req.backgroundColorDark())))) {
            details.put(e.getKey(), e.getValue());
        }
        audit.record(cu.companyId(), cu.userId(), "COMPANY_BRANDING_UPDATED", "Company", cu.companyId(), details);
        return get(cu);
    }

    @Transactional
    public Branding setLogo(CurrentUser cu, byte[] bytes) {
        checkOwner(cu);
        if (bytes == null || bytes.length == 0) throw new InvalidRequestException("Elegí una imagen.");
        if (bytes.length > MAX_LOGO_BYTES) throw new InvalidRequestException("La imagen no puede pesar más de 512 KB.");
        String type = sniff(bytes);
        if (type == null) throw new InvalidRequestException("El logo tiene que ser una imagen PNG, JPG o WebP.");
        ensureRow(cu.companyId());
        db.update("update company_branding set logo = ?, logo_type = ?, logo_version = logo_version + 1, updated_at = now() where company_id = ?",
                bytes, type, cu.companyId());
        audit.record(cu.companyId(), cu.userId(), "COMPANY_LOGO_UPDATED", "Company", cu.companyId(),
                Map.of("type", type, "bytes", bytes.length));
        return get(cu);
    }

    @Transactional
    public Branding removeLogo(CurrentUser cu) {
        checkOwner(cu);
        int n = db.update("update company_branding set logo = null, logo_type = null, logo_version = logo_version + 1, updated_at = now() where company_id = ? and logo is not null",
                cu.companyId());
        if (n > 0) audit.record(cu.companyId(), cu.userId(), "COMPANY_LOGO_REMOVED", "Company", cu.companyId(), Map.of());
        return get(cu);
    }

    @Transactional(readOnly = true)
    public Logo logo(CurrentUser cu) {
        return db.query("select logo, logo_type, logo_version from company_branding where company_id = ? and logo is not null",
                        (rs, i) -> new Logo(rs.getBytes(1), rs.getString(2), rs.getInt(3)), cu.companyId())
                .stream().findFirst().orElseThrow(() -> new NotFoundException("La empresa no tiene logo."));
    }

    private void checkOwner(CurrentUser cu) {
        if (!cu.isOwner()) throw new ForbiddenException("Solo el dueño puede cambiar la apariencia de la empresa.");
    }

    private void ensureRow(Long companyId) {
        db.update("insert into company_branding (company_id) values (?) on conflict (company_id) do nothing", companyId);
    }

    /** Tipo real por los primeros bytes (no se confía en el nombre ni en el Content-Type). Sin SVG: puede llevar scripts. */
    static String sniff(byte[] b) {
        if (b.length >= 8 && (b[0] & 0xff) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') return "image/png";
        if (b.length >= 3 && (b[0] & 0xff) == 0xff && (b[1] & 0xff) == 0xd8 && (b[2] & 0xff) == 0xff) return "image/jpeg";
        if (b.length >= 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') return "image/webp";
        return null;
    }

    private static String lower(String hex) {
        return hex == null ? null : hex.toLowerCase();
    }

    private static String nz(String v) {
        return v == null ? "por defecto" : v.toLowerCase();
    }
}
