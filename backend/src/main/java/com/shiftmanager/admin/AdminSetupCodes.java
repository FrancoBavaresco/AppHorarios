package com.shiftmanager.admin;

import com.shiftmanager.auth.User;
import com.shiftmanager.employee.InvitationTokens;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Código de activación del primer ingreso al panel de soporte. Solo sale en el registro (log) del servidor: así, quien
 * se registra con un correo de PLATFORM_ADMIN_EMAILS que no es suyo no puede activar el panel. En memoria: si el
 * servidor se reinicia, se genera otro.
 */
@Component
class AdminSetupCodes {
    private static final Logger log = LoggerFactory.getLogger(AdminSetupCodes.class);

    private final Map<Long, String> codes = new ConcurrentHashMap<>();

    /** Escribe en el log el código vigente (lo genera si hace falta). */
    void announce(User user) {
        log.warn("Panel de soporte: código de activación para {}: {}", user.getEmail(), codeFor(user.getId()));
    }

    String codeFor(Long userId) {
        return codes.computeIfAbsent(userId, id -> InvitationTokens.newToken());
    }

    boolean matches(Long userId, String code) {
        String expected = codes.get(userId);
        return expected != null && MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
                code.trim().getBytes(StandardCharsets.UTF_8));
    }

    void clear(Long userId) { codes.remove(userId); }
}
