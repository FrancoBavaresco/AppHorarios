package com.shiftmanager.auth;

import com.shiftmanager.audit.AuditService;
import com.shiftmanager.auth.AuthDtos.*;
import com.shiftmanager.common.error.ConflictException;
import com.shiftmanager.auth.GoogleTokenVerifier.GoogleIdentity;
import com.shiftmanager.common.error.ForbiddenException;
import com.shiftmanager.common.error.InvalidRequestException;
import com.shiftmanager.common.error.NotFoundException;
import com.shiftmanager.common.error.PasswordNeededException;
import com.shiftmanager.common.error.TooManyAttemptsException;
import com.shiftmanager.common.security.CurrentUser;
import com.shiftmanager.common.security.JwtService;
import com.shiftmanager.company.Company;
import com.shiftmanager.company.CompanyRepository;
import com.shiftmanager.employee.EmployeeProfile;
import com.shiftmanager.employee.EmployeeProfileRepository;
import com.shiftmanager.employee.InvitationRepository;
import com.shiftmanager.employee.JoinRequestRepository;
import com.shiftmanager.employee.Membership;
import com.shiftmanager.employee.MembershipRepository;
import com.shiftmanager.employee.Role;
import com.shiftmanager.scheduling.ShiftTypeService;
import com.shiftmanager.branch.BranchService;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

@Service
public class AuthService {
    private static final String INVALID_LOGIN = "Correo o contraseña incorrectos.";

    private final UserRepository users;
    private final CompanyRepository companies;
    private final MembershipRepository memberships;
    private final EmployeeProfileRepository profiles;
    private final ShiftTypeService shiftTypes;
    private final BranchService branches;
    private final PasswordEncoder encoder;
    private final JwtService jwt;
    private final AuditService audit;
    private final GoogleTokenVerifier google;
    private final JoinRequestRepository joinRequests;
    private final InvitationRepository invitations;
    private final EmailVerificationService verification;
    /** Empresas nuevas por hora en todo el servidor (0 = sin tope). */
    private final int maxRegistrations;
    // Hash ficticio para igualar tiempos de respuesta cuando el usuario no existe
    private final String dummyHash;

    public AuthService(UserRepository users, CompanyRepository companies, MembershipRepository memberships,
                       EmployeeProfileRepository profiles, PasswordEncoder encoder, JwtService jwt, AuditService audit,
                       ShiftTypeService shiftTypes, BranchService branches, GoogleTokenVerifier google,
                       JoinRequestRepository joinRequests, InvitationRepository invitations,
                       EmailVerificationService verification,
                       @org.springframework.beans.factory.annotation.Value("${app.security.register-max-per-hour:20}") int maxRegistrations) {
        this.verification = verification;
        this.maxRegistrations = maxRegistrations;
        this.invitations = invitations;
        this.google = google;
        this.joinRequests = joinRequests;
        this.users = users;
        this.companies = companies;
        this.memberships = memberships;
        this.profiles = profiles;
        this.shiftTypes = shiftTypes;
        this.branches = branches;
        this.encoder = encoder;
        this.jwt = jwt;
        this.audit = audit;
        this.dummyHash = encoder.encode("timing-equalizer");
    }

    /** RF-01: alta de empresa con su encargado responsable. */
    @Transactional
    public TokenResponse register(RegisterRequest req) {
        if (users.existsByEmail(req.email())) {
            throw new ConflictException("Ya existe una cuenta con ese correo.");
        }
        User user = users.save(new User(req.email(), encoder.encode(req.password()), req.firstName(), req.lastName()));
        verification.send(user);
        return createCompany(user, req.companyName(), req.timeZone());
    }

    /** Alta de empresa con Google: el dueño es la cuenta de Google, con una contraseña elegida en el momento. */
    @Transactional
    public TokenResponse googleRegister(GoogleRegisterRequest req) {
        GoogleIdentity id = google.verify(req.credential());
        if (users.findByGoogleSubject(id.subject()).isPresent() || users.existsByEmail(id.email())) {
            throw new ConflictException("Ya existe una cuenta con " + id.email() + ": iniciá sesión con Google.");
        }
        User user = users.save(new User(id.email(), newPassword(id.email(), req.password()), id.firstName(), id.lastName()));
        linkVerified(user, id);
        return createCompany(user, req.companyName(), req.timeZone());
    }

    private TokenResponse createCompany(User user, String companyName, String timeZone) {
        if (maxRegistrations > 0) {
            companies.lockRegistrations();
            if (companies.countByCreatedAtAfter(java.time.Instant.now().minusSeconds(3600)) >= maxRegistrations) {
                throw new TooManyAttemptsException("Se registraron muchas empresas en poco tiempo. Probá de nuevo en una hora.", 3600);
            }
        }
        Company company = companies.save(new Company(companyName, timeZone));
        Membership m = memberships.save(new Membership(company, user, Role.OWNER));
        m.accept(java.time.Instant.now());
        profiles.save(new EmployeeProfile(m));
        shiftTypes.createDefaults(company.getId());
        branches.assignInitial(user.getId(), m, branches.createDefault(company.getId()),
                java.time.LocalDate.now(java.time.ZoneId.of(timeZone)));

        audit.record(company.getId(), user.getId(), "COMPANY_REGISTERED", "Company", company.getId(),
                Map.of("name", company.getName(), "manager", user.getEmail()));
        return tokenFor(m, false);
    }

    @Transactional
    public TokenResponse login(LoginRequest req) {
        User user = users.findByEmail(req.email()).orElse(null);
        if (user == null || !user.hasPassword()) {
            encoder.matches(req.password(), dummyHash);
            throw new BadCredentialsException(INVALID_LOGIN);
        }
        if (!encoder.matches(req.password(), user.getPasswordHash()) || !user.isActive()) {
            throw new BadCredentialsException(INVALID_LOGIN);
        }
        if (encoder.upgradeEncoding(user.getPasswordHash())) {
            user.setPasswordHash(encoder.encode(req.password()));
        }
        return enter(user, req.companyId(), req.remember());
    }

    /**
     * Entrar con Google: la cuenta se encuentra por su identificador de Google o, la primera vez, por el correo.
     * Si falta la contraseña (crearla o confirmarla para vincular) ⇒ {@link PasswordNeededException}.
     */
    @Transactional
    public TokenResponse googleLogin(GoogleLoginRequest req) {
        GoogleIdentity id = google.verify(req.credential());
        User user = users.findByGoogleSubject(id.subject()).or(() -> users.findByEmail(id.email()))
                .orElseThrow(() -> new NotFoundException("No hay una cuenta con " + id.email()
                        + ". Si tu empresa ya usa Shift Manager, pedile a tu encargado el link para unirte; si no, registrala."));
        if (!user.isActive()) throw new BadCredentialsException("La cuenta está desactivada.");
        acceptInvitations(user);
        // Primero si puede entrar: a quien espera la aprobación no se le pide la contraseña en vano
        TokenResponse session = enter(user, req.companyId(), req.remember());
        secureGoogle(user, id, req.password());
        return session;
    }

    /** Busca (o crea) la cuenta de quien se identificó con Google, con la misma regla de contraseña que el ingreso. */
    @Transactional
    public User googleUser(GoogleIdentity id, String password) {
        User user = users.findByGoogleSubject(id.subject()).or(() -> users.findByEmail(id.email())).orElse(null);
        if (user == null) {
            user = users.save(new User(id.email(), newPassword(id.email(), password), id.firstName(), id.lastName()));
            linkVerified(user, id);
            return user;
        }
        if (!user.isActive()) throw new BadCredentialsException("La cuenta está desactivada.");
        acceptInvitations(user);
        secureGoogle(user, id, password);
        return user;
    }

    /** Google verificó que el correo es suyo: eso alcanza para aceptar las invitaciones pendientes, sin el enlace. */
    private void acceptInvitations(User user) {
        java.time.Instant now = java.time.Instant.now();
        for (Membership m : memberships.findInvitedByUser(user.getId())) {
            m.accept(now);
            invitations.findOpenByMembership(m.getId()).forEach(i -> i.accept(now));
            audit.record(m.getCompany().getId(), user.getId(), "INVITATION_ACCEPTED", "Membership", m.getId(), Map.of("via", "GOOGLE"));
        }
    }

    /** Correo de la cuenta de Google (para el freno de intentos, que cuenta por correo). */
    public String googleEmail(String credential) {
        return google.verify(credential).email();
    }

    /**
     * Toda cuenta que usa Google tiene también contraseña, y es la misma para los dos ingresos: sin contraseña, se elige
     * ahora (Google ya probó que el correo es suyo); con contraseña y otro Google o ninguno, hay que escribirla para vincular.
     */
    private void secureGoogle(User user, GoogleIdentity id, String password) {
        boolean linked = id.subject().equals(user.getGoogleSubject());
        if (!user.hasPassword()) {
            user.setPasswordHash(newPassword(user.getEmail(), password));
            audit.record(null, user.getId(), "PASSWORD_CREATED", "User", user.getId(), null);
        } else if (!linked) {
            if (password == null || password.isEmpty()) {
                throw new PasswordNeededException(PasswordNeededException.Step.CONFIRM, user.getEmail());
            }
            if (!encoder.matches(password, user.getPasswordHash())) throw new BadCredentialsException("La contraseña no es correcta.");
        }
        linkVerified(user, id);
        if (!linked) audit.record(null, user.getId(), "GOOGLE_LINKED", "User", user.getId(), null);
    }

    /** Google ya verificó el correo de su cuenta; vale para la nuestra si es el mismo. */
    private static void linkVerified(User user, GoogleIdentity id) {
        user.linkGoogle(id.subject());
        if (user.getEmail().equalsIgnoreCase(id.email())) user.verifyEmail(java.time.Instant.now());
    }

    /** Hash de la contraseña elegida al entrar con Google; si no la mandó, se la pide. */
    private String newPassword(String email, String password) {
        if (password == null || password.isEmpty()) {
            throw new PasswordNeededException(PasswordNeededException.Step.CREATE, email);
        }
        if (password.isBlank() || password.length() < 8) {
            throw new InvalidRequestException("La contraseña debe tener entre 8 y 72 caracteres");
        }
        return encoder.encode(password);
    }

    public String googleClientId() {
        return google.clientId();
    }

    private TokenResponse enter(User user, Long companyId, boolean remember) {
        List<Membership> active = memberships.findActiveByUser(user.getId());
        if (active.isEmpty()) {
            var pending = joinRequests.findPendingByUser(user.getId());
            if (!pending.isEmpty()) {
                throw new ForbiddenException("Tu solicitud para unirte a " + pending.getFirst().getCompany().getName()
                        + " está esperando la aprobación del encargado.");
            }
            if (!memberships.findInvitedByUser(user.getId()).isEmpty()) {
                throw new ForbiddenException("Tenés una invitación pendiente: abrí el enlace que te mandó tu encargado.");
            }
            throw new ForbiddenException("La cuenta no pertenece a ninguna empresa activa.");
        }
        Membership chosen = companyId == null
                ? active.getFirst()
                : active.stream().filter(m -> m.getCompany().getId().equals(companyId)).findFirst()
                        .orElseThrow(() -> new ForbiddenException("No pertenece a esa empresa."));
        return tokenFor(chosen, remember);
    }

    @Transactional(readOnly = true)
    public TokenResponse switchCompany(CurrentUser cu, Long companyId, boolean remember) {
        Membership m = memberships.findActive(cu.userId(), companyId)
                .orElseThrow(() -> new ForbiddenException("No pertenece a esa empresa."));
        return tokenFor(m, remember);
    }

    @Transactional(readOnly = true)
    public TokenResponse refresh(CurrentUser cu, boolean remembered) {
        if (!remembered) throw new ForbiddenException("Esta sesión no se renueva: volvé a ingresar cuando venza.");
        return switchCompany(cu, cu.companyId(), true);
    }

    @Transactional(readOnly = true)
    public MeResponse me(CurrentUser cu) {
        Membership m = memberships.findActive(cu.userId(), cu.companyId())
                .orElseThrow(() -> new ForbiddenException("Membresía inactiva."));
        return meFor(m);
    }

    /** Emite un token para una membresía ya validada por el llamador. */
    public TokenResponse issueFor(Membership m) {
        return tokenFor(m, false);
    }

    private TokenResponse tokenFor(Membership m, boolean remember) {
        JwtService.IssuedToken t = jwt.issue(m, remember);
        return new TokenResponse(t.token(), t.expiresAt(), meFor(m));
    }

    private MeResponse meFor(Membership m) {
        User u = m.getUser();
        List<CompanyOption> options = memberships.findActiveByUser(u.getId()).stream()
                .map(x -> new CompanyOption(x.getCompany().getId(), x.getCompany().getName(), x.getRole()))
                .toList();
        return new MeResponse(u.getId(), u.getEmail(), u.getFirstName(), u.getLastName(),
                m.getCompany().getId(), m.getCompany().getName(), m.getRole(), options, verification.needed(u));
    }
}
