package com.shiftmanager.admin;

import com.shiftmanager.audit.AuditService;
import com.shiftmanager.auth.User;
import com.shiftmanager.auth.UserRepository;
import com.shiftmanager.common.security.JwtService;
import jakarta.validation.constraints.NotBlank;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalLong;

/**
 * Ingreso de administradores: correo habilitado en la configuración + contraseña + código TOTP. La primera vez se
 * pide además el código de activación del log del servidor ({@link AdminSetupCodes}), devuelve la clave para cargarla
 * en la app autenticadora y se confirma con el primer código.
 */
@Service
public class AdminAuthService {
    public enum Status { SETUP_REQUIRED, ENROLL, CODE_REQUIRED, OK }

    public record AdminLoginRequest(@NotBlank String email, @NotBlank String password, String code, String setupCode) {}

    /** secret/otpauthUrl solo en ENROLL; accessToken/expiresAt solo en OK. */
    public record AdminLoginResponse(Status status, String secret, String otpauthUrl, String accessToken, Instant expiresAt) {}

    private static final String ISSUER = "Shift Manager Admin";

    private final AdminAccess access;
    private final UserRepository users;
    private final PlatformAdminRepository admins;
    private final PasswordEncoder encoder;
    private final JwtService jwt;
    private final AuditService audit;
    private final AdminSetupCodes setupCodes;
    private final String dummyHash;

    public AdminAuthService(AdminAccess access, UserRepository users, PlatformAdminRepository admins,
                            PasswordEncoder encoder, JwtService jwt, AuditService audit, AdminSetupCodes setupCodes) {
        this.setupCodes = setupCodes;
        this.access = access;
        this.users = users;
        this.admins = admins;
        this.encoder = encoder;
        this.jwt = jwt;
        this.audit = audit;
        this.dummyHash = encoder.encode("timing-equalizer");
    }

    @Transactional(noRollbackFor = BadCredentialsException.class)
    public AdminLoginResponse login(AdminLoginRequest req) {
        String email = req.email().trim().toLowerCase(Locale.ROOT);
        User user = users.findByEmail(email).orElse(null);
        boolean ok = user != null && user.isActive() && user.hasPassword() && access.allowed(email)
                && encoder.matches(req.password(), user.getPasswordHash());
        if (user == null || !user.hasPassword()) encoder.matches(req.password(), dummyHash);
        if (!ok) throw new BadCredentialsException("Credenciales inválidas.");

        PlatformAdmin admin = admins.findById(user.getId()).orElseGet(() -> admins.save(new PlatformAdmin(user.getId())));
        if (!admin.isEnabled()) throw new BadCredentialsException("Credenciales inválidas.");
        if (!admin.isEnrolled()) {
            // El registro no verifica el correo: activar el panel exige además acceso al servidor
            if (req.setupCode() == null || req.setupCode().isBlank()) {
                setupCodes.announce(user);
                return new AdminLoginResponse(Status.SETUP_REQUIRED, null, null, null, null);
            }
            if (!setupCodes.matches(user.getId(), req.setupCode())) {
                audit.record(null, user.getId(), "ADMIN_LOGIN_FAILED", "PlatformAdmin", user.getId(), Map.of("reason", "setup"));
                throw new BadCredentialsException("Código de activación incorrecto.");
            }
        }
        admin.ensureSecret();

        if (req.code() == null || req.code().isBlank()) {
            return admin.isEnrolled()
                    ? new AdminLoginResponse(Status.CODE_REQUIRED, null, null, null, null)
                    : new AdminLoginResponse(Status.ENROLL, admin.getTotpSecret(),
                        Totp.otpauthUrl(ISSUER, email, admin.getTotpSecret()), null, null);
        }
        OptionalLong step = Totp.verify(admin.getTotpSecret(), req.code(), Instant.now());
        if (step.isEmpty() || step.getAsLong() <= admin.getLastStep()) {
            audit.record(null, user.getId(), "ADMIN_LOGIN_FAILED", "PlatformAdmin", user.getId(), Map.of("reason", "code"));
            throw new BadCredentialsException("Código incorrecto o ya usado.");
        }
        boolean firstTime = !admin.isEnrolled();
        admin.accept(step.getAsLong());
        if (firstTime) setupCodes.clear(user.getId());
        audit.record(null, user.getId(), firstTime ? "ADMIN_ENROLLED" : "ADMIN_LOGIN", "PlatformAdmin", user.getId(), null);
        var token = jwt.issueAdmin(user.getId());
        return new AdminLoginResponse(Status.OK, null, null, token.token(), token.expiresAt());
    }
}
