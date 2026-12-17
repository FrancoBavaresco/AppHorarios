package com.shiftmanager.auth;

import com.shiftmanager.audit.AuditService;
import com.shiftmanager.auth.AuthDtos.*;
import com.shiftmanager.common.error.ConflictException;
import com.shiftmanager.common.error.ForbiddenException;
import com.shiftmanager.common.security.CurrentUser;
import com.shiftmanager.common.security.JwtService;
import com.shiftmanager.company.Company;
import com.shiftmanager.company.CompanyRepository;
import com.shiftmanager.employee.EmployeeProfile;
import com.shiftmanager.employee.EmployeeProfileRepository;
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
    // Hash ficticio para igualar tiempos de respuesta cuando el usuario no existe
    private final String dummyHash;

    public AuthService(UserRepository users, CompanyRepository companies, MembershipRepository memberships,
                       EmployeeProfileRepository profiles, PasswordEncoder encoder, JwtService jwt, AuditService audit,
                       ShiftTypeService shiftTypes, BranchService branches) {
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
        Company company = companies.save(new Company(req.companyName(), req.timeZone()));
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
        List<Membership> active = memberships.findActiveByUser(user.getId());
        if (active.isEmpty()) {
            throw new ForbiddenException("La cuenta no pertenece a ninguna empresa activa.");
        }
        Membership chosen = req.companyId() == null
                ? active.getFirst()
                : active.stream().filter(m -> m.getCompany().getId().equals(req.companyId())).findFirst()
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
