package com.shiftmanager.auth;

import com.shiftmanager.common.error.InvalidRequestException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.Set;

/**
 * Verifica el ID token que entrega «Continuar con Google» (Google Identity Services): firma con las claves públicas de
 * Google, emisor, audiencia (nuestro ID de cliente), vigencia y correo verificado.
 */
@Component
public class GoogleTokenVerifier {
    public record GoogleIdentity(String subject, String email, String firstName, String lastName) {}

    private static final Set<String> ISSUERS = Set.of("accounts.google.com", "https://accounts.google.com");
    private static final String JWKS = "https://www.googleapis.com/oauth2/v3/certs";

    private final String clientId;
    private volatile JwtDecoder decoder;

    public GoogleTokenVerifier(@Value("${app.google.client-id:}") String clientId) {
        this.clientId = clientId;
    }

    public boolean enabled() {
        return StringUtils.hasText(clientId);
    }

    public String clientId() {
        return enabled() ? clientId : null;
    }

    public GoogleIdentity verify(String credential) {
        if (!enabled()) throw new InvalidRequestException("El inicio de sesión con Google no está configurado.");
        if (!StringUtils.hasText(credential) || credential.length() > 4096) throw new InvalidRequestException("Credencial de Google inválida.");
        Jwt jwt;
        try {
            jwt = decoder().decode(credential);
        } catch (JwtException e) {
            throw new InvalidRequestException("No se pudo validar tu cuenta de Google. Probá de nuevo.");
        }
        String email = jwt.getClaimAsString("email");
        if (!StringUtils.hasText(email) || !Boolean.TRUE.equals(jwt.getClaimAsBoolean("email_verified"))) {
            throw new InvalidRequestException("Tu cuenta de Google no tiene un correo verificado.");
        }
        String first = jwt.getClaimAsString("given_name"), last = jwt.getClaimAsString("family_name");
        if (!StringUtils.hasText(first)) first = email.substring(0, email.indexOf('@'));
        if (!StringUtils.hasText(last)) last = "-";
        return new GoogleIdentity(jwt.getSubject(), email.trim().toLowerCase(), first, last);
    }

    private JwtDecoder decoder() {
        if (decoder == null) {
            synchronized (this) {
                if (decoder == null) {
                    NimbusJwtDecoder d = NimbusJwtDecoder.withJwkSetUri(JWKS).build();
                    d.setJwtValidator(new DelegatingOAuth2TokenValidator<>(new JwtTimestampValidator(), jwt -> {
                        boolean ok = ISSUERS.contains(String.valueOf(jwt.getClaimAsString("iss")))
                                && jwt.getAudience() != null && jwt.getAudience().contains(clientId);
                        return ok ? OAuth2TokenValidatorResult.success()
                                : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "Emisor o audiencia inválidos", null));
                    }));
                    decoder = d;
                }
            }
        }
        return decoder;
    }
}
