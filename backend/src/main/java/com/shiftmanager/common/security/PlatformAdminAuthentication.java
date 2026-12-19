package com.shiftmanager.common.security;

import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

import java.util.List;

/**
 * Sesión de un administrador de la plataforma (soporte). No pertenece a ninguna empresa: no sirve para las
 * pantallas de empresa ({@link CurrentUserProvider} la rechaza) y solo abre /api/admin/**.
 */
public class PlatformAdminAuthentication extends AbstractAuthenticationToken {
    public record PlatformAdminPrincipal(Long userId, String email) {}

    private final PlatformAdminPrincipal principal;
    private final Jwt jwt;

    public PlatformAdminAuthentication(PlatformAdminPrincipal principal, Jwt jwt) {
        super(List.of(new SimpleGrantedAuthority("ROLE_PLATFORM_ADMIN")));
        this.principal = principal;
        this.jwt = jwt;
        setAuthenticated(true);
    }

    @Override public Object getCredentials() { return jwt; }
    @Override public PlatformAdminPrincipal getPrincipal() { return principal; }
}
