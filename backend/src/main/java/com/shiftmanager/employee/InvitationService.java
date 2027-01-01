package com.shiftmanager.employee;

import com.shiftmanager.audit.AuditService;
import com.shiftmanager.auth.AuthDtos.TokenResponse;
import com.shiftmanager.auth.AuthService;
import com.shiftmanager.common.error.ConflictException;
import com.shiftmanager.common.error.NotFoundException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

@Service
public class InvitationService {
    private static final String INVALID = "La invitación no es válida o ya venció. Pedile una nueva a tu encargado.";

    private final InvitationRepository invitations;
    private final PasswordEncoder encoder;
    private final AuthService auth;
    private final AuditService audit;
    private final com.shiftmanager.auth.EmailVerificationService verification;

    public InvitationService(InvitationRepository invitations, PasswordEncoder encoder, AuthService auth, AuditService audit,
                             com.shiftmanager.auth.EmailVerificationService verification) {
        this.verification = verification;
        this.invitations = invitations;
        this.encoder = encoder;
        this.auth = auth;
        this.audit = audit;
    }

    public record InvitationInfo(String companyName, String email, String firstName, String lastName,
                                 boolean existingAccount) {}

    @Transactional(readOnly = true)
    public InvitationInfo info(String token) {
        Invitation inv = usable(token);
        var m = inv.getMembership();
        return new InvitationInfo(m.getCompany().getName(), m.getUser().getEmail(),
                m.getUser().getFirstName(), m.getUser().getLastName(),
                m.getUser().hasAccount());
    }

    /** Correo invitado (para el freno de intentos, que cuenta por correo). */
    @Transactional(readOnly = true)
    public String email(String token) {
        return usable(token).getMembership().getUser().getEmail();
    }

    /**
     * Cuenta nueva: se elige la contraseña. Con cuenta previa hacen falta el enlace y su contraseña: el enlace solo
     * no alcanza (lo ve quien invita) y la cuenta sola tampoco (pudo crearla otro con ese correo).
     */
    @Transactional
    public TokenResponse accept(String token, String password) {
        Invitation inv = usable(token);
        Membership m = inv.getMembership();
        var user = m.getUser();
        if (!user.hasAccount()) {
            user.setPasswordHash(encoder.encode(password));
        } else if (!user.hasPassword()) {
            throw new ConflictException("Tu cuenta entra con Google: iniciá sesión con Google para aceptar la invitación.");
        } else if (!encoder.matches(password, user.getPasswordHash())) {
            throw new BadCredentialsException("Ya existe una cuenta con ese correo y la contraseña no es la correcta.");
        }
        Instant now = Instant.now();
        m.accept(now);
        inv.accept(now);
        // Con el enlace que llegó por correo queda confirmado; con el que se compartió a mano, hay que confirmarlo
        if (inv.isMailToken(InvitationTokens.hash(token))) user.verifyEmail(now);
        else verification.send(user, inv.getCompanyId());
        audit.record(inv.getCompanyId(), user.getId(), "INVITATION_ACCEPTED", EmployeeService.ENTITY, m.getId(), null);
        return auth.issueFor(m);
    }

    private Invitation usable(String token) {
        if (token == null || token.length() > 100) throw new NotFoundException(INVALID);
        Invitation inv = invitations.findByTokenHash(InvitationTokens.hash(token))
                .orElseThrow(() -> new NotFoundException(INVALID));
        Membership m = inv.getMembership();
        if (!inv.isUsable(Instant.now()) || !m.isActive() || !m.getUser().isActive() || !m.getCompany().isActive()) {
            throw new NotFoundException(INVALID);
        }
        return inv;
    }
}
