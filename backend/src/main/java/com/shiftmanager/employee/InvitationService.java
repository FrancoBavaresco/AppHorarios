package com.shiftmanager.employee;

import com.shiftmanager.audit.AuditService;
import com.shiftmanager.auth.AuthDtos.TokenResponse;
import com.shiftmanager.auth.AuthService;
import com.shiftmanager.common.error.ConflictException;
import com.shiftmanager.common.error.NotFoundException;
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

    public InvitationService(InvitationRepository invitations, PasswordEncoder encoder, AuthService auth, AuditService audit) {
        this.invitations = invitations;
        this.encoder = encoder;
        this.auth = auth;
        this.audit = audit;
    }

    public record InvitationInfo(String companyName, String email, String firstName, String lastName) {}

    @Transactional(readOnly = true)
    public InvitationInfo info(String token) {
        Invitation inv = usable(token);
        var m = inv.getMembership();
        return new InvitationInfo(m.getCompany().getName(), m.getUser().getEmail(),
                m.getUser().getFirstName(), m.getUser().getLastName());
    }

    @Transactional
    public TokenResponse accept(String token, String password) {
        Invitation inv = usable(token);
        Membership m = inv.getMembership();
        var user = m.getUser();
        if (user.hasAccount()) {
            throw new ConflictException("Ya tenés una cuenta. Iniciá sesión con tu contraseña o con Google.");
        }
        user.setPasswordHash(encoder.encode(password));
        Instant now = Instant.now();
        inv.accept(now);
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
