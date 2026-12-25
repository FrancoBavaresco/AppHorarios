package com.shiftmanager.common.security;

import com.shiftmanager.employee.Membership;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

@Service
public class JwtService {
    public static final String CLAIM_COMPANY = "cid";
    /** Sesión larga («Mantener la sesión iniciada»): dura más y se puede renovar. */
    public static final String CLAIM_REMEMBER = "rem";
    /** Sesión de administrador de la plataforma (sin empresa). */
    public static final String CLAIM_ADMIN = "adm";

    private final JwtEncoder encoder;
    private final AppProperties props;

    private final long adminSessionMinutes;

    public JwtService(JwtEncoder encoder, AppProperties props,
                      @org.springframework.beans.factory.annotation.Value("${app.admin.session-minutes:60}") long adminSessionMinutes) {
        this.encoder = encoder;
        this.props = props;
        this.adminSessionMinutes = adminSessionMinutes;
    }

    public IssuedToken issue(Membership membership, boolean remember) {
        Instant now = Instant.now();
        Instant exp = remember ? now.plus(props.jwt().rememberDays(), ChronoUnit.DAYS) : now.plus(props.jwt().ttlMinutes(), ChronoUnit.MINUTES);
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(props.jwt().issuer())
                .subject(String.valueOf(membership.getUser().getId()))
                .issuedAt(now)
                .expiresAt(exp)
                .claim(CLAIM_COMPANY, membership.getCompany().getId())
                .claim(CLAIM_REMEMBER, remember)
                .build();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        String token = encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
        return new IssuedToken(token, exp);
    }

    /** Sesión de soporte: corta (app.admin.session-minutes) y sin empresa. */
    public IssuedToken issueAdmin(Long userId) {
        Instant now = Instant.now();
        Instant exp = now.plus(adminSessionMinutes, ChronoUnit.MINUTES);
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(props.jwt().issuer())
                .subject(String.valueOf(userId))
                .issuedAt(now)
                .expiresAt(exp)
                .claim(CLAIM_ADMIN, true)
                .build();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        return new IssuedToken(encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue(), exp);
    }

    public record IssuedToken(String token, Instant expiresAt) {}
}
