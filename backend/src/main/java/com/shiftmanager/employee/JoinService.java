package com.shiftmanager.employee;

import com.shiftmanager.audit.AuditService;
import com.shiftmanager.auth.AuthDtos.TokenResponse;
import com.shiftmanager.auth.AuthService;
import com.shiftmanager.auth.GoogleTokenVerifier;
import com.shiftmanager.auth.User;
import com.shiftmanager.auth.UserRepository;
import com.shiftmanager.common.error.ConflictException;
import com.shiftmanager.common.error.NotFoundException;
import com.shiftmanager.common.security.AppProperties;
import com.shiftmanager.common.security.CurrentUser;
import com.shiftmanager.common.validation.MaxBytes;
import com.shiftmanager.company.Company;
import com.shiftmanager.company.CompanyRepository;
import com.shiftmanager.employee.EmployeeDtos.CreateEmployeeRequest;
import com.shiftmanager.employee.EmployeeDtos.EmployeeResponse;
import com.shiftmanager.employee.EmployeeDtos.WorkData;
import com.shiftmanager.notification.NotificationService;
import com.shiftmanager.notification.NotificationType;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * RF-02 (alta por link): el encargado comparte un link de la empresa (WhatsApp, etc.); quien lo abre se registra con
 * Google o con correo y contraseña y queda como solicitud pendiente hasta que un encargado la aprueba.
 */
@Service
public class JoinService {
    public record JoinInfo(String companyName, boolean googleEnabled) {}
    public record JoinLink(String url, boolean enabled) {}
    public record JoinLinkUpdate(boolean enabled) {}
    public record PasswordJoin(
            @NotBlank @Size(max = 100) String firstName,
            @NotBlank @Size(max = 100) String lastName,
            @NotBlank @Email @Size(max = 254) String email,
            @NotBlank @MaxBytes(72) @Size(min = 8, max = 72, message = "La contraseña debe tener entre 8 y 72 caracteres") String password) {}
    public record GoogleJoin(@NotBlank @Size(max = 4096) String credential, @MaxBytes(72) @Size(max = 72) String password) {}
    /** status PENDING: espera aprobación; MEMBER: ya pertenecía a la empresa (token para entrar). */
    public record JoinResult(String status, String companyName, String email, TokenResponse token) {}
    public record JoinRequestResponse(Long id, String firstName, String lastName, String email, String via, Instant createdAt) {}
    public record ApproveRequest(Role role, Long branchId,
                                 @DecimalMin(value = "0", message = "No puede ser negativo")
                                 @DecimalMax(value = "168", message = "Una semana tiene 168 horas")
                                 @Digits(integer = 3, fraction = 2) BigDecimal weeklyHours) {}

    private static final String INVALID = "El link para unirse no es válido o fue desactivado. Pedile uno nuevo a tu encargado.";
    static final String ENTITY = "JoinRequest";
    /** Pedidos sin responder por empresa: el link es público y sin tope cualquiera la llenaría de pedidos falsos. */
    static final int MAX_PENDING = 50;
    /** Con pedidos ya pendientes no se repite el aviso a quien tiene uno sin leer de las últimas 24 horas. */
    private static final java.time.Duration NOTICE_EVERY = java.time.Duration.ofDays(1);

    private final CompanyRepository companies;
    private final UserRepository users;
    private final MembershipRepository memberships;
    private final JoinRequestRepository requests;
    private final EmployeeService employees;
    private final AuthService auth;
    private final GoogleTokenVerifier google;
    private final NotificationService notifications;
    private final AuditService audit;
    private final PasswordEncoder encoder;
    private final AppProperties props;
    private final com.shiftmanager.auth.EmailVerificationService verification;

    public JoinService(CompanyRepository companies, UserRepository users, MembershipRepository memberships,
                       JoinRequestRepository requests, EmployeeService employees, AuthService auth,
                       GoogleTokenVerifier google, NotificationService notifications, AuditService audit,
                       PasswordEncoder encoder, AppProperties props, com.shiftmanager.auth.EmailVerificationService verification) {
        this.verification = verification;
        this.companies = companies;
        this.users = users;
        this.memberships = memberships;
        this.requests = requests;
        this.employees = employees;
        this.auth = auth;
        this.google = google;
        this.notifications = notifications;
        this.audit = audit;
        this.encoder = encoder;
        this.props = props;
    }

    // ------------------------------------------------------------------ encargado: el link

    @Transactional
    public JoinLink link(CurrentUser cu) {
        Company c = company(cu);
        if (c.getJoinCode() == null) c.setJoinCode(InvitationTokens.newToken());
        return toLink(c);
    }

    /** Un código nuevo deja sin efecto el link que ya circulaba. */
    @Transactional
    public JoinLink regenerate(CurrentUser cu) {
        Company c = company(cu);
        c.setJoinCode(InvitationTokens.newToken());
        audit.record(c.getId(), cu.userId(), "JOIN_LINK_REGENERATED", "Company", c.getId(), null);
        return toLink(c);
    }

    @Transactional
    public JoinLink setEnabled(CurrentUser cu, boolean enabled) {
        Company c = company(cu);
        if (c.getJoinCode() == null) c.setJoinCode(InvitationTokens.newToken());
        c.setJoinEnabled(enabled);
        audit.record(c.getId(), cu.userId(), enabled ? "JOIN_LINK_ENABLED" : "JOIN_LINK_DISABLED", "Company", c.getId(), null);
        return toLink(c);
    }

    // ------------------------------------------------------------------ público: unirse

    @Transactional(readOnly = true)
    public JoinInfo info(String code) {
        return new JoinInfo(usable(code).getName(), google.enabled());
    }

    @Transactional
    public JoinResult joinWithPassword(String code, PasswordJoin req) {
        Company c = usable(code);
        String email = req.email().trim().toLowerCase();
        User user = users.findByEmail(email).orElse(null);
        if (user == null) {
            user = users.save(new User(email, encoder.encode(req.password()), req.firstName(), req.lastName()));
        } else if (!user.hasAccount()) {
            // Invitada a mano y todavía sin cuenta: no se puede reclamar el correo sin probar que es suyo.
            throw new ConflictException("Ese correo tiene una invitación pendiente: usá el enlace que te mandó tu encargado"
                    + " o «Continuar con Google».");
        } else if (!user.hasPassword()) {
            throw new BadCredentialsException("Ese correo entra con Google: usá «Continuar con Google».");
        } else if (!encoder.matches(req.password(), user.getPasswordHash())) {
            // La cuenta ya existe: solo su dueño puede pedir unirse con ella.
            throw new BadCredentialsException("Ya existe una cuenta con ese correo: escribí tu contraseña actual o usá Google.");
        } else if (!user.isActive()) {
            throw new BadCredentialsException("La cuenta está desactivada.");
        }
        return join(c, user, JoinRequest.Via.PASSWORD);
    }

    @Transactional
    public JoinResult joinWithGoogle(String code, GoogleJoin req) {
        Company c = usable(code);
        User user = auth.googleUser(google.verify(req.credential()), req.password());
        return join(c, user, JoinRequest.Via.GOOGLE);
    }

    private JoinResult join(Company c, User user, JoinRequest.Via via) {
        var existing = memberships.findByCompany(c.getId()).stream()
                .filter(m -> m.getUser().getId().equals(user.getId())).findFirst();
        if (existing.isPresent()) {
            if (!existing.get().isActive()) {
                throw new ConflictException("Tu cuenta en " + c.getName() + " está dada de baja. Hablá con tu encargado.");
            }
            if (!existing.get().isAccepted()) {
                throw new ConflictException("Ya tenés una invitación pendiente de " + c.getName()
                        + ": usá el enlace que te mandó tu encargado o «Continuar con Google».");
            }
            return new JoinResult("MEMBER", c.getName(), user.getEmail(), auth.issueFor(existing.get()));
        }
        if (!requests.existsByCompanyIdAndUserIdAndStatus(c.getId(), user.getId(), JoinRequest.Status.PENDING)) {
            companies.lock(c.getId()); // de a uno: una ráfaga no pasa el tope
            long waiting = requests.countByCompanyIdAndStatus(c.getId(), JoinRequest.Status.PENDING);
            if (waiting >= MAX_PENDING) {
                throw new ConflictException(c.getName() + " tiene muchos pedidos sin responder. Avisale a tu encargado y probá más tarde.");
            }
            JoinRequest r = requests.save(new JoinRequest(c, user, via));
            audit.record(c.getId(), user.getId(), "JOIN_REQUESTED", ENTITY, r.getId(),
                    Map.of("email", user.getEmail(), "via", via.name()));
            List<Long> managers = managerIds(c.getId());
            if (waiting > 0) managers = notifications.withoutUnread(c.getId(), managers, NotificationType.JOIN_REQUESTED, NOTICE_EVERY);
            notifications.notify(c.getId(), managers, NotificationType.JOIN_REQUESTED,
                    user.getFirstName() + " " + user.getLastName() + " pidió unirse a la empresa",
                    user.getEmail() + " · Revisalo en Empleados para aprobarlo y asignarle sucursal. Si se suman más personas, las vas a ver ahí.", ENTITY, r.getId());
        }
        return new JoinResult("PENDING", c.getName(), user.getEmail(), null);
    }

    // ------------------------------------------------------------------ encargado: solicitudes

    @Transactional(readOnly = true)
    public List<JoinRequestResponse> pending(CurrentUser cu) {
        return requests.findPending(cu.companyId()).stream().map(r -> new JoinRequestResponse(r.getId(),
                r.getUser().getFirstName(), r.getUser().getLastName(), r.getUser().getEmail(), r.getVia().name(),
                r.getCreatedAt())).toList();
    }

    /** Aprobar = el mismo alta que la manual (sucursal, rol, auditoría), sin invitación porque la persona pidió sumarse desde su cuenta. */
    @Transactional
    public EmployeeResponse approve(CurrentUser cu, Long id, ApproveRequest req) {
        JoinRequest r = pendingRequest(cu, id);
        User u = r.getUser();
        if (!u.isActive()) throw new ConflictException("La cuenta de esa persona está desactivada.");
        WorkData work = req == null || req.weeklyHours() == null ? null
                : new WorkData(null, null, null, null, req.weeklyHours(), null, null, null);
        EmployeeResponse created = employees.createAccepted(cu, new CreateEmployeeRequest(u.getFirstName(), u.getLastName(),
                u.getEmail(), req == null ? null : req.role(), work, req == null ? null : req.branchId())).employee();
        r.review(true, cu.userId(), Instant.now());
        // Recién ahora se le pide confirmar el correo: con el link solo, cualquiera haría escribir a direcciones ajenas
        verification.send(u, cu.companyId());
        audit.record(cu.companyId(), cu.userId(), "JOIN_APPROVED", ENTITY, r.getId(), Map.of("email", u.getEmail()));
        notifications.notify(cu.companyId(), List.of(u.getId()), NotificationType.JOIN_APPROVED,
                "Ya sos parte de " + r.getCompany().getName(),
                "Tu encargado aprobó tu solicitud. Ya podés ver tus turnos.", ENTITY, r.getId());
        return created;
    }

    @Transactional
    public void reject(CurrentUser cu, Long id) {
        JoinRequest r = pendingRequest(cu, id);
        r.review(false, cu.userId(), Instant.now());
        audit.record(cu.companyId(), cu.userId(), "JOIN_REJECTED", ENTITY, r.getId(), Map.of("email", r.getUser().getEmail()));
    }

    /** Rechaza todos los pendientes de una vez (p. ej. si el link cayó en malas manos). Devuelve cuántos. */
    @Transactional
    public int rejectAll(CurrentUser cu) {
        List<JoinRequest> list = requests.findPending(cu.companyId());
        list.forEach(r -> reject(cu, r.getId()));
        return list.size();
    }

    // ------------------------------------------------------------------ apoyo

    private JoinRequest pendingRequest(CurrentUser cu, Long id) {
        JoinRequest r = requests.findInCompany(id, cu.companyId())
                .orElseThrow(() -> new NotFoundException("Solicitud no encontrada"));
        if (r.getStatus() != JoinRequest.Status.PENDING) throw new ConflictException("La solicitud ya fue resuelta.");
        return r;
    }

    private Company usable(String code) {
        if (code == null || code.isBlank() || code.length() > 64) throw new NotFoundException(INVALID);
        Company c = companies.findByJoinCode(code).orElseThrow(() -> new NotFoundException(INVALID));
        if (!c.isJoinEnabled() || !c.isActive()) throw new NotFoundException(INVALID);
        return c;
    }

    private Company company(CurrentUser cu) {
        return companies.findById(cu.companyId()).orElseThrow(() -> new NotFoundException("Empresa no encontrada"));
    }

    private List<Long> managerIds(Long companyId) {
        return memberships.findActiveManagers(companyId).stream().map(m -> m.getUser().getId()).toList();
    }

    private JoinLink toLink(Company c) {
        return new JoinLink(props.frontendUrl().replaceAll("/+$", "") + "/join/" + c.getJoinCode(), c.isJoinEnabled());
    }
}
