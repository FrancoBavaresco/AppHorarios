package com.shiftmanager.auth;

import com.shiftmanager.audit.AuditService;
import com.shiftmanager.auth.AuthDtos.*;
import com.shiftmanager.common.error.ConflictException;
import com.shiftmanager.auth.GoogleTokenVerifier.GoogleIdentity;
import com.shiftmanager.common.error.ForbiddenException;
import com.shiftmanager.common.error.NotFoundException;
import com.shiftmanager.common.security.CurrentUser;
import com.shiftmanager.common.security.JwtService;
import com.shiftmanager.company.Company;
import com.shiftmanager.company.CompanyRepository;
import com.shiftmanager.employee.EmployeeProfile;
import com.shiftmanager.employee.EmployeeProfileRepository;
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
    // Hash ficticio para igualar tiempos de respuesta cuando el usuario no existe
    private final String dummyHash;

    public AuthService(UserRepository users, CompanyRepository companies, MembershipRepository memberships,
                       EmployeeProfileRepository profiles, PasswordEncoder encoder, JwtService jwt, AuditService audit,
                       ShiftTypeService shiftTypes, BranchService branches, GoogleTokenVerifier google,
                       JoinRequestRepository joinRequests) {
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
        return createCompany(user, req.companyName(), req.timeZone());
    }

    /** Alta de empresa con Google: el encargado es la cuenta de Google (sin contraseña). */
    @Transactional
    public TokenResponse googleRegister(GoogleRegisterRequest req) {
        GoogleIdentity id = google.verify(req.credential());
        if (users.findByGoogleSubject(id.subject()).isPresent() || users.existsByEmail(id.email())) {
            throw new ConflictException("Ya existe una cuenta con " + id.email() + ": iniciá sesión con Google.");
        }
        User user = new User(id.email(), null, id.firstName(), id.lastName());
        user.linkGoogle(id.subject());
        return createCompany(users.save(user), req.companyName(), req.timeZone());
    }

    private TokenResponse createCompany(User user, String companyName, String timeZone) {
        Company company = companies.save(new Company(companyName, timeZone));
        Membership m = memberships.save(new Membership(company, user, Role.MANAGER));
        profiles.save(new EmployeeProfile(m));
        shiftTypes.createDefaults(company.getId());
        branches.assignInitial(user.getId(), m, branches.createDefault(company.getId()), java.time.LocalDate.now());

        audit.record(company.getId(), user.getId(), "COMPANY_REGISTERED", "Company", company.getId(),
                Map.of("name", company.getName(), "manager", user.getEmail()));
        return tokenFor(m);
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
        return enter(user, req.companyId());
    }

    /** Entrar con Google: la cuenta se encuentra por su identificador de Google o, la primera vez, por el correo. */
    @Transactional
    public TokenResponse googleLogin(GoogleLoginRequest req) {
        GoogleIdentity id = google.verify(req.credential());
        User user = users.findByGoogleSubject(id.subject()).or(() -> users.findByEmail(id.email()))
                .orElseThrow(() -> new NotFoundException("No hay una cuenta con " + id.email()
                        + ". Si tu empresa ya usa Shift Manager, pedile a tu encargado el link para unirte; si no, registrala."));
        if (!user.isActive()) throw new BadCredentialsException("La cuenta está desactivada.");
        if (user.getGoogleSubject() == null) user.linkGoogle(id.subject()); // Google verificó que el correo es suyo
        return enter(user, req.companyId());
    }

    /** Busca (o crea, sin contraseña) la cuenta de quien se identificó con Google; vincula Google si hacía falta. */
    @Transactional
    public User googleUser(GoogleIdentity id) {
        User user = users.findByGoogleSubject(id.subject()).or(() -> users.findByEmail(id.email()))
                .orElseGet(() -> users.save(new User(id.email(), null, id.firstName(), id.lastName())));
        if (!user.isActive()) throw new BadCredentialsException("La cuenta está desactivada.");
        if (user.getGoogleSubject() == null) user.linkGoogle(id.subject());
        return user;
    }

    public AuthConfig config() {
        return new AuthConfig(google.clientId());
    }

    private TokenResponse enter(User user, Long companyId) {
        List<Membership> active = memberships.findActiveByUser(user.getId());
        if (active.isEmpty()) {
            var pending = joinRequests.findPendingByUser(user.getId());
            if (!pending.isEmpty()) {
                throw new ForbiddenException("Tu solicitud para unirte a " + pending.getFirst().getCompany().getName()
                        + " está esperando la aprobación del encargado.");
            }
            throw new ForbiddenException("La cuenta no pertenece a ninguna empresa activa.");
        }
        Membership chosen = companyId == null
                ? active.getFirst()
                : active.stream().filter(m -> m.getCompany().getId().equals(companyId)).findFirst()
                        .orElseThrow(() -> new ForbiddenException("No pertenece a esa empresa."));
        return tokenFor(chosen);
    }

    @Transactional(readOnly = true)
    public TokenResponse switchCompany(CurrentUser cu, Long companyId) {
        Membership m = memberships.findActive(cu.userId(), companyId)
                .orElseThrow(() -> new ForbiddenException("No pertenece a esa empresa."));
        return tokenFor(m);
    }

    @Transactional(readOnly = true)
    public MeResponse me(CurrentUser cu) {
        Membership m = memberships.findActive(cu.userId(), cu.companyId())
                .orElseThrow(() -> new ForbiddenException("Membresía inactiva."));
        return meFor(m);
    }

    /** Emite un token para una membresía ya validada por el llamador. */
    public TokenResponse issueFor(Membership m) {
        return tokenFor(m);
    }

    private TokenResponse tokenFor(Membership m) {
        JwtService.IssuedToken t = jwt.issue(m);
        return new TokenResponse(t.token(), t.expiresAt(), meFor(m));
    }

    private MeResponse meFor(Membership m) {
        User u = m.getUser();
        List<CompanyOption> options = memberships.findActiveByUser(u.getId()).stream()
                .map(x -> new CompanyOption(x.getCompany().getId(), x.getCompany().getName(), x.getRole()))
                .toList();
        return new MeResponse(u.getId(), u.getEmail(), u.getFirstName(), u.getLastName(),
                m.getCompany().getId(), m.getCompany().getName(), m.getRole(), options);
    }
}
