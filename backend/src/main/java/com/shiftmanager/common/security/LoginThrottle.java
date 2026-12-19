package com.shiftmanager.common.security;

import com.shiftmanager.common.error.TooManyAttemptsException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * Freno contra quien prueba contraseñas: cuenta los intentos fallidos por correo y por IP (en memoria) y, al
 * pasar el límite, rechaza con 429 hasta que termina la ventana, aunque la contraseña sea la correcta.
 * Un ingreso correcto borra los fallos de ese correo. Se usa en el login y al sumarse con una cuenta existente.
 * El límite por IP viene apagado (0): detrás de un túnel (Tailscale Funnel) todas las visitas pueden llegar con
 * la misma IP y bloquearía a todos.
 */
@Component
public class LoginThrottle {

    private record Failures(int count, Instant since) {}

    private final Map<String, Failures> failures = new ConcurrentHashMap<>();
    private final int maxPerEmail;
    private final int maxPerIp;
    private final Duration window;
    private final Clock clock;

    @org.springframework.beans.factory.annotation.Autowired
    public LoginThrottle(@Value("${app.security.login-max-failures:5}") int maxPerEmail,
                         @Value("${app.security.login-max-failures-per-ip:0}") int maxPerIp,
                         @Value("${app.security.login-lock-minutes:15}") int lockMinutes) {
        this(maxPerEmail, maxPerIp, Duration.ofMinutes(lockMinutes), Clock.systemUTC());
    }

    LoginThrottle(int maxPerEmail, int maxPerIp, Duration window, Clock clock) {
        this.maxPerEmail = maxPerEmail;
        this.maxPerIp = maxPerIp;
        this.window = window;
        this.clock = clock;
    }

    /** Ejecuta el intento: si está bloqueado lo rechaza sin probar la contraseña; registra el resultado. */
    public <T> T attempt(String email, HttpServletRequest request, Supplier<T> action) {
        String emailKey = "email:" + (email == null ? "" : email.trim().toLowerCase(Locale.ROOT));
        String ipKey = "ip:" + clientIp(request);
        check(emailKey, maxPerEmail);
        if (maxPerIp > 0) check(ipKey, maxPerIp);
        try {
            T result = action.get();
            failures.remove(emailKey);
            return result;
        } catch (BadCredentialsException ex) {
            fail(emailKey);
            if (maxPerIp > 0) fail(ipKey);
            throw ex;
        }
    }

    /** Si ese correo está bloqueado ahora por intentos fallidos (para el diagnóstico de soporte). */
    public boolean isLocked(String email) {
        Failures f = current("email:" + (email == null ? "" : email.trim().toLowerCase(Locale.ROOT)));
        return f != null && f.count() >= maxPerEmail;
    }

    /** Soporte: borra los intentos fallidos de ese correo. Devuelve si estaba bloqueado. */
    public boolean unlock(String email) {
        boolean locked = isLocked(email);
        failures.remove("email:" + (email == null ? "" : email.trim().toLowerCase(Locale.ROOT)));
        return locked;
    }

    private void check(String key, int max) {
        Failures f = current(key);
        if (f != null && f.count() >= max) {
            Duration left = Duration.between(clock.instant(), f.since().plus(window));
            throw new TooManyAttemptsException(Math.max(1, left.toSeconds()));
        }
    }

    private void fail(String key) {
        Instant now = clock.instant();
        failures.compute(key, (k, f) -> f == null || expired(f, now) ? new Failures(1, now) : new Failures(f.count() + 1, f.since()));
        if (failures.size() > 10_000) failures.values().removeIf(f -> expired(f, now));
    }

    private Failures current(String key) {
        Failures f = failures.get(key);
        if (f != null && expired(f, clock.instant())) {
            failures.remove(key, f);
            return null;
        }
        return f;
    }

    private boolean expired(Failures f, Instant now) {
        return !f.since().plus(window).isAfter(now);
    }

    /** Detrás de Caddy la IP real llega en X-Forwarded-For (Caddy reemplaza el valor que manda el cliente). */
    private static String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) return forwarded.split(",")[0].trim();
        return request.getRemoteAddr();
    }
}
