package com.shiftmanager.common.security;

import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/** Punto único para obtener la identidad y la empresa activa del request. */
@Component
public class CurrentUserProvider {
    public CurrentUser get() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth instanceof CurrentUserAuthentication cua) {
            return cua.getPrincipal();
        }
        throw new AuthenticationCredentialsNotFoundException("No autenticado");
    }

    /** La sesión actual es de las que se mantienen (al cambiar de empresa se conserva). */
    public boolean remembered() {
        return SecurityContextHolder.getContext().getAuthentication() instanceof CurrentUserAuthentication cua && cua.remembered();
    }
}
