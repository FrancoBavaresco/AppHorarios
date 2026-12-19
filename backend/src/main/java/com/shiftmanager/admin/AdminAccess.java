package com.shiftmanager.admin;

import com.shiftmanager.auth.UserRepository;
import com.shiftmanager.common.security.PlatformAdminAuthentication;
import com.shiftmanager.common.security.PlatformAdminAuthentication.PlatformAdminPrincipal;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Quién es administrador de la plataforma: solo los correos de {@code app.admin.emails} (variable
 * PLATFORM_ADMIN_EMAILS), nunca algo que se configure desde la app. Se revalida en cada request: sacar un correo
 * de la lista corta el acceso al instante.
 */
@Component
public class AdminAccess {
    private final Set<String> emails;
    private final UserRepository users;
    private final PlatformAdminRepository admins;

    public AdminAccess(@Value("${app.admin.emails:}") String emails, UserRepository users, PlatformAdminRepository admins) {
        this.emails = Arrays.stream(emails.split(",")).map(e -> e.trim().toLowerCase(Locale.ROOT))
                .filter(e -> !e.isEmpty()).collect(Collectors.toUnmodifiableSet());
        this.users = users;
        this.admins = admins;
    }

    public boolean allowed(String email) {
        return email != null && emails.contains(email.trim().toLowerCase(Locale.ROOT));
    }

    @Transactional(readOnly = true)
    public PlatformAdminAuthentication authenticate(Jwt jwt) {
        Long userId = Long.valueOf(jwt.getSubject());
        var user = users.findById(userId).filter(u -> u.isActive() && allowed(u.getEmail()))
                .orElseThrow(() -> new DisabledException("Sin acceso de administrador"));
        admins.findById(userId).filter(a -> a.isEnabled() && a.isEnrolled())
                .orElseThrow(() -> new DisabledException("Sin acceso de administrador"));
        return new PlatformAdminAuthentication(new PlatformAdminPrincipal(user.getId(), user.getEmail()), jwt);
    }
}
