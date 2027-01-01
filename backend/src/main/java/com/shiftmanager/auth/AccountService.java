package com.shiftmanager.auth;

import com.shiftmanager.audit.AuditService;
import com.shiftmanager.auth.AuthDtos.*;
import com.shiftmanager.common.error.ConflictException;
import com.shiftmanager.common.error.ForbiddenException;
import com.shiftmanager.common.error.InvalidRequestException;
import com.shiftmanager.common.error.NotFoundException;
import com.shiftmanager.common.security.CurrentUser;
import com.shiftmanager.employee.EmployeeProfile;
import com.shiftmanager.employee.EmployeeProfileRepository;
import com.shiftmanager.employee.Membership;
import com.shiftmanager.employee.MembershipRepository;
import com.shiftmanager.employee.Role;
import com.shiftmanager.notification.NotificationService;
import com.shiftmanager.notification.NotificationType;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Lo que cada persona cambia de su propia cuenta: nombre (vale en todas sus empresas), teléfono (de la empresa activa) y contraseña. */
@Service
public class AccountService {
    private final MembershipRepository memberships;
    private final EmployeeProfileRepository profiles;
    private final PasswordResetRepository resets;
    private final PasswordEncoder encoder;
    private final AuthService auth;
    private final AuditService audit;
    private final NotificationService notifications;
    private final UserRepository users;
    private final EmailVerificationService verification;
    private final com.shiftmanager.audit.AuditLogRepository log;
    /** Cada corrección manda un correo a una dirección sin confirmar. */
    private static final int EMAIL_CHANGES_PER_DAY = 3;

    public AccountService(MembershipRepository memberships, EmployeeProfileRepository profiles, PasswordResetRepository resets,
                          PasswordEncoder encoder, AuthService auth, AuditService audit,
                          NotificationService notifications, UserRepository users, EmailVerificationService verification,
                          com.shiftmanager.audit.AuditLogRepository log) {
        this.users = users;
        this.verification = verification;
        this.log = log;
        this.memberships = memberships;
        this.profiles = profiles;
        this.resets = resets;
        this.encoder = encoder;
        this.auth = auth;
        this.audit = audit;
        this.notifications = notifications;
    }

    @Transactional(readOnly = true)
    public AccountResponse get(CurrentUser cu) {
        Membership m = own(cu);
        return response(m, profiles.findByMembershipId(m.getId()).orElse(null));
    }

    @Transactional
    public AccountResponse update(CurrentUser cu, AccountRequest req) {
        Membership m = own(cu);
        User user = m.getUser();
        EmployeeProfile profile = profiles.findByMembershipId(m.getId()).orElseGet(() -> profiles.save(new EmployeeProfile(m)));
        String first = req.firstName().trim(), last = req.lastName().trim();
        String phone = req.phone() == null || req.phone().isBlank() ? null : req.phone().trim();

        Map<String, Object> changes = new LinkedHashMap<>();
        if (!user.getFirstName().equals(first) || !user.getLastName().equals(last)) {
            changes.put("name", first + " " + last);
            user.setName(first, last);
        }
        if (!Objects.equals(profile.getPhone(), phone)) {
            changes.put("phone", phone == null ? "—" : phone);
            profile.setPhone(phone);
        }
        // Mismo registro que cuando lo edita el encargado: aparece en el historial de la ficha
        if (!changes.isEmpty()) audit.record(cu.companyId(), cu.userId(), "EMPLOYEE_UPDATED", "Membership", m.getId(), changes);
        return response(m, profile);
    }

    /** Corrige un correo mal escrito. Uno ya confirmado no se cambia desde la app: con él se recupera la cuenta. */
    @Transactional
    public TokenResponse changeEmail(CurrentUser cu, ChangeEmailRequest req, boolean remember) {
        Membership m = own(cu);
        User user = m.getUser();
        checkPassword(user, req.password());
        if (!emailEditable(user)) throw new ConflictException("Tu correo ya está confirmado: no se puede cambiar.");
        String before = user.getEmail(), email = req.email().trim().toLowerCase();
        if (email.equals(before)) throw new InvalidRequestException("Ese ya es tu correo.");
        if (log.countByActorUserIdAndActionAndCreatedAtAfter(user.getId(), "EMAIL_CHANGED", Instant.now().minus(java.time.Duration.ofDays(1))) >= EMAIL_CHANGES_PER_DAY) {
            throw new ConflictException("Ya cambiaste el correo varias veces hoy. Probá mañana.");
        }
        // La invitación de otra empresa se mandó al correo anterior: cambiarlo la pasaría a otra persona
        if (!memberships.findInvitedByUser(user.getId()).isEmpty()) {
            throw new ConflictException("Tenés una invitación pendiente de otra empresa a este correo: aceptala antes de cambiarlo.");
        }
        if (users.findByEmail(email).isPresent()) throw new ConflictException("Ese correo ya está en uso.");
        user.correctEmail(email);
        Instant now = Instant.now();
        resets.findOpenByUser(user.getId()).forEach(r -> r.revoke(now)); // los enlaces fueron al correo anterior
        audit.record(null, user.getId(), "EMAIL_CHANGED", "User", user.getId(), null);
        audit.record(cu.companyId(), cu.userId(), "EMPLOYEE_UPDATED", "Membership", m.getId(), Map.of("email", before + " → " + email));
        verification.send(user, cu.companyId());
        return auth.switchCompany(cu, cu.companyId(), remember);
    }

    private static boolean emailEditable(User u) { return !u.isEmailVerified() && u.getGoogleSubject() == null; }

    /** Cierra las demás sesiones, anula los enlaces de restablecer pendientes y devuelve una sesión nueva para seguir acá. */
    @Transactional
    public TokenResponse changePassword(CurrentUser cu, ChangePasswordRequest req, boolean remember) {
        User user = own(cu).getUser();
        checkPassword(user, req.currentPassword());
        if (req.newPassword().isBlank()) throw new InvalidRequestException("La contraseña debe tener entre 8 y 72 caracteres");
        if (req.newPassword().equals(req.currentPassword())) {
            throw new InvalidRequestException("La contraseña nueva tiene que ser distinta de la actual.");
        }
        Instant now = Instant.now();
        user.setPasswordHash(encoder.encode(req.newPassword()));
        user.revokeSessions(now);
        resets.findOpenByUser(user.getId()).forEach(r -> r.revoke(now));
        audit.record(null, user.getId(), "PASSWORD_CHANGED", "User", user.getId(), null);
        return auth.switchCompany(cu, cu.companyId(), remember);
    }

    /**
     * El dueño le pasa su rol a un encargado y queda como encargado. Es la única forma de cambiar de dueño: siempre hay
     * exactamente uno por empresa. Devuelve la sesión con el rol nuevo.
     */
    @Transactional
    public TokenResponse transferOwnership(CurrentUser cu, TransferOwnershipRequest req, boolean remember) {
        // En fila con otro traspaso o con una baja o cambio de rol simultáneos; los datos se leen recién después
        memberships.lock(cu.membershipId());
        memberships.lock(req.membershipId());
        Membership from = own(cu);
        if (from.getRole() != Role.OWNER) throw new ForbiddenException("Solo el dueño puede pasar su rol.");
        checkPassword(from.getUser(), req.password());
        Membership to = memberships.findInCompany(req.membershipId(), cu.companyId())
                .orElseThrow(() -> new NotFoundException("Encargado no encontrado"));
        if (to.getRole() != Role.MANAGER || !to.isActive() || !to.isAccepted() || !to.getUser().isActive()) {
            throw new ConflictException("El rol de dueño solo se le puede pasar a un encargado activo que ya haya aceptado la invitación.");
        }
        from.setRole(Role.MANAGER);
        to.setRole(Role.OWNER);

        String before = name(from.getUser()), after = name(to.getUser()), company = from.getCompany().getName();
        Map<String, Object> details = Map.of("from", before, "to", after);
        for (Membership m : List.of(from, to)) {
            audit.record(cu.companyId(), cu.userId(), "OWNERSHIP_TRANSFERRED", "Membership", m.getId(), details);
        }
        notifications.notify(cu.companyId(), List.of(to.getUser().getId()), NotificationType.OWNERSHIP_TRANSFERRED,
                "Ahora sos el dueño de " + company, before + " te pasó el rol de dueño. Ya podés administrar a los encargados.", null, null);
        // También a quien lo pasó: si no fue esa persona, se entera
        notifications.notify(cu.companyId(), List.of(cu.userId()), NotificationType.OWNERSHIP_TRANSFERRED,
                "Pasaste el rol de dueño de " + company, after + " es el nuevo dueño. Vos quedaste como encargado.", null, null);
        return auth.switchCompany(cu, cu.companyId(), remember);
    }

    /** El borrado lo hace la empresa (PersonalDataService), que puede tener que conservar registros laborales: acá solo se pide. */
    @Transactional
    public AccountResponse requestErasure(CurrentUser cu, ErasureRequest req) {
        memberships.lock(cu.membershipId());
        Membership m = own(cu);
        if (m.getRole() == Role.OWNER) throw new ConflictException("Sos el dueño de la empresa: primero pasale el rol a un encargado desde «Empresa».");
        checkPassword(m.getUser(), req.password());
        if (m.getErasureRequestedAt() != null) throw new ConflictException("Ya lo pediste: falta que te respondan.");
        m.setErasureRequestedAt(Instant.now());
        audit.record(cu.companyId(), cu.userId(), "ERASURE_REQUESTED", "Membership", m.getId(), null);
        // A un encargado solo lo administra el dueño
        List<Long> who = memberships.findActiveManagers(cu.companyId()).stream()
                .filter(x -> !x.getId().equals(m.getId()) && (m.getRole() == Role.EMPLOYEE || x.getRole() == Role.OWNER))
                .map(x -> x.getUser().getId()).toList();
        notifications.notify(cu.companyId(), who, NotificationType.ERASURE_REQUESTED, name(m.getUser()) + " pidió que se borren sus datos",
                "Abrí su ficha para ver qué hacer.", "Membership", m.getId());
        return get(cu);
    }

    @Transactional
    public AccountResponse cancelErasure(CurrentUser cu) {
        Membership m = own(cu);
        if (m.getErasureRequestedAt() != null) {
            m.setErasureRequestedAt(null);
            audit.record(cu.companyId(), cu.userId(), "ERASURE_CANCELLED", "Membership", m.getId(), null);
        }
        return get(cu);
    }

    private void checkPassword(User user, String password) {
        if (!user.hasPassword()) {
            throw new ConflictException("Tu cuenta todavía no tiene contraseña: salí y volvé a entrar con Google para elegirla.");
        }
        if (!encoder.matches(password, user.getPasswordHash())) {
            throw new BadCredentialsException("La contraseña actual no es correcta.");
        }
    }

    private static String name(User u) {
        return u.getFirstName() + " " + u.getLastName();
    }

    private Membership own(CurrentUser cu) {
        return memberships.findActive(cu.userId(), cu.companyId())
                .orElseThrow(() -> new ForbiddenException("Membresía inactiva."));
    }

    private static AccountResponse response(Membership m, EmployeeProfile p) {
        User u = m.getUser();
        return new AccountResponse(u.getEmail(), u.getFirstName(), u.getLastName(), p == null ? null : p.getPhone(), u.hasPassword(),
                emailEditable(u), m.getErasureRequestedAt());
    }
}
