package com.shiftmanager.employee;

import com.shiftmanager.audit.AuditLog;
import com.shiftmanager.audit.AuditLogRepository;
import com.shiftmanager.audit.AuditService;
import com.shiftmanager.auth.User;
import com.shiftmanager.auth.UserRepository;
import com.shiftmanager.common.error.ConflictException;
import com.shiftmanager.common.error.NotFoundException;
import com.shiftmanager.common.security.AppProperties;
import com.shiftmanager.common.security.CurrentUser;
import com.shiftmanager.company.Company;
import com.shiftmanager.company.CompanyRepository;
import com.shiftmanager.employee.EmployeeDtos.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * RF-02: gestión de empleados. Todas las operaciones se limitan a la empresa activa del encargado.
 * Los empleados nunca se eliminan físicamente: se desactiva su membresía.
 */
@Service
public class EmployeeService {
    public static final String ENTITY = "Membership";

    private final MembershipRepository memberships;
    private final EmployeeProfileRepository profiles;
    private final InvitationRepository invitations;
    private final UserRepository users;
    private final CompanyRepository companies;
    private final AuditService audit;
    private final AuditLogRepository auditLogs;
    private final AppProperties props;

    public EmployeeService(MembershipRepository memberships, EmployeeProfileRepository profiles,
                           InvitationRepository invitations, UserRepository users, CompanyRepository companies,
                           AuditService audit, AuditLogRepository auditLogs, AppProperties props) {
        this.memberships = memberships;
        this.profiles = profiles;
        this.invitations = invitations;
        this.users = users;
        this.companies = companies;
        this.audit = audit;
        this.auditLogs = auditLogs;
        this.props = props;
    }

    // ------------------------------------------------------------------ consultas

    @Transactional(readOnly = true)
    public List<EmployeeResponse> list(CurrentUser cu, boolean includeInactive) {
        Map<Long, EmployeeProfile> byMembership = profiles.findByCompanyId(cu.companyId()).stream()
                .collect(Collectors.toMap(p -> p.getMembership().getId(), Function.identity()));
        return memberships.findByCompany(cu.companyId()).stream()
                .filter(m -> includeInactive || m.isActive())
                .map(m -> toResponse(m, byMembership.get(m.getId())))
                .toList();
    }

    @Transactional(readOnly = true)
    public EmployeeResponse get(CurrentUser cu, Long id) {
        Membership m = find(cu, id);
        return toResponse(m, profiles.findByMembershipId(id).orElse(null));
    }

    @Transactional(readOnly = true)
    public List<HistoryEntry> history(CurrentUser cu, Long id) {
        find(cu, id);
        List<AuditLog> logs = auditLogs.findByCompanyIdAndEntityTypeAndEntityIdOrderByCreatedAtDesc(cu.companyId(), ENTITY, id);
        Set<Long> actorIds = logs.stream().map(AuditLog::getActorUserId).filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, String> names = users.findAllById(actorIds).stream()
                .collect(Collectors.toMap(User::getId, u -> u.getFirstName() + " " + u.getLastName()));
        return logs.stream()
                .map(l -> new HistoryEntry(l.getCreatedAt(), l.getAction(), names.get(l.getActorUserId()), l.getDetails()))
                .toList();
    }

    // ------------------------------------------------------------------ alta

    @Transactional
    public CreateEmployeeResponse create(CurrentUser cu, CreateEmployeeRequest req) {
        Company company = companies.findById(cu.companyId()).orElseThrow(() -> new NotFoundException("Empresa no encontrada"));
        Role role = req.role() == null ? Role.EMPLOYEE : req.role();
        WorkData work = normalize(req.work());
        checkCodeFree(cu.companyId(), work.employeeCode(), null);

        User user = users.findByEmail(req.email()).orElse(null);
        if (user != null && memberships.existsByCompanyIdAndUserId(cu.companyId(), user.getId())) {
            throw new ConflictException("Esa persona ya pertenece a la empresa. Si está dada de baja, reactivala.");
        }
        if (user == null) {
            user = users.save(new User(req.email(), null, req.firstName(), req.lastName()));
        }
        Membership m = memberships.save(new Membership(company, user, role));
        EmployeeProfile profile = new EmployeeProfile(m);
        apply(profile, work);
        profiles.save(profile);

        // Un usuario que ya tiene cuenta (en otra empresa) entra con su contraseña: no necesita invitación.
        InvitationLink link = user.hasPassword() ? null : issueInvitation(cu, m);

        Map<String, Object> details = new HashMap<>();
        details.put("email", user.getEmail());
        details.put("role", role.name());
        details.put("existingAccount", user.hasPassword());
        audit.record(cu.companyId(), cu.userId(), "EMPLOYEE_CREATED", ENTITY, m.getId(), details);
        return new CreateEmployeeResponse(toResponse(m, profile), link);
    }

    // ------------------------------------------------------------------ modificación

    @Transactional
    public EmployeeResponse update(CurrentUser cu, Long id, UpdateEmployeeRequest req) {
        Membership m = find(cu, id);
        User user = m.getUser();
        EmployeeProfile profile = profiles.findByMembershipId(id).orElseGet(() -> profiles.save(new EmployeeProfile(m)));
        WorkData work = normalize(req.work());
        checkCodeFree(cu.companyId(), work.employeeCode(), id);

        Map<String, Object> changes = new LinkedHashMap<>();
        boolean nameChanged = !user.getFirstName().equals(req.firstName().trim())
                || !user.getLastName().equals(req.lastName().trim());
        if (nameChanged) {
            // El nombre es del usuario, no de la empresa: solo se edita si no pertenece a otras empresas.
            if (!namesEditable(user)) {
                throw new ConflictException("El nombre de esta persona lo administra su propia cuenta.");
            }
            changes.put("name", req.firstName().trim() + " " + req.lastName().trim());
            user.setName(req.firstName(), req.lastName());
        }
        if (m.getRole() != req.role()) {
            if (m.getRole() == Role.MANAGER && m.isActive()) ensureNotLastManager(cu.companyId());
            if (m.getId().equals(cu.membershipId())) {
                throw new ConflictException("No podés cambiar tu propio rol.");
            }
            changes.put("role", m.getRole() + " → " + req.role());
            m.setRole(req.role());
        }
        diff(changes, "employeeCode", profile.getEmployeeCode(), work.employeeCode());
        diff(changes, "position", profile.getPosition(), work.position());
        diff(changes, "phone", profile.getPhone(), work.phone());
        diff(changes, "hireDate", profile.getHireDate(), work.hireDate());
        diff(changes, "weeklyHours", profile.getWeeklyHours(), work.weeklyHours());
        diff(changes, "notes", profile.getNotes(), work.notes());
        apply(profile, work);

        if (!changes.isEmpty()) {
            audit.record(cu.companyId(), cu.userId(), "EMPLOYEE_UPDATED", ENTITY, id, changes);
        }
        return toResponse(m, profile);
    }

    @Transactional
    public EmployeeResponse deactivate(CurrentUser cu, Long id) {
        Membership m = find(cu, id);
        if (m.getId().equals(cu.membershipId())) throw new ConflictException("No podés darte de baja a vos mismo.");
        if (!m.isActive()) throw new ConflictException("El empleado ya está dado de baja.");
        if (m.getRole() == Role.MANAGER) ensureNotLastManager(cu.companyId());
        m.setActive(false);
        Instant now = Instant.now();
        invitations.findOpenByMembership(id).forEach(i -> i.revoke(now));
        audit.record(cu.companyId(), cu.userId(), "EMPLOYEE_DEACTIVATED", ENTITY, id, null);
        return get(cu, id);
    }

    @Transactional
    public EmployeeResponse activate(CurrentUser cu, Long id) {
        Membership m = find(cu, id);
        if (m.isActive()) throw new ConflictException("El empleado ya está activo.");
        m.setActive(true);
        audit.record(cu.companyId(), cu.userId(), "EMPLOYEE_ACTIVATED", ENTITY, id, null);
        return get(cu, id);
    }

    @Transactional
    public InvitationLink resendInvitation(CurrentUser cu, Long id) {
        Membership m = find(cu, id);
        if (!m.isActive()) throw new ConflictException("Reactivá al empleado antes de invitarlo.");
        if (m.getUser().hasPassword()) throw new ConflictException("Esta persona ya tiene su cuenta activa.");
        InvitationLink link = issueInvitation(cu, m);
        audit.record(cu.companyId(), cu.userId(), "INVITATION_RESENT", ENTITY, id, null);
        return link;
    }

    // ------------------------------------------------------------------ helpers

    private InvitationLink issueInvitation(CurrentUser cu, Membership m) {
        Instant now = Instant.now();
        invitations.findOpenByMembership(m.getId()).forEach(i -> i.revoke(now));
        String token = InvitationTokens.newToken();
        Instant expires = now.plus(props.invitationTtlDays(), ChronoUnit.DAYS);
        invitations.save(new Invitation(m, InvitationTokens.hash(token), expires, cu.userId()));
        String base = props.frontendUrl().replaceAll("/+$", "");
        return new InvitationLink(base + "/invite/" + token, expires);
    }

    private Membership find(CurrentUser cu, Long id) {
        return memberships.findInCompany(id, cu.companyId())
                .orElseThrow(() -> new NotFoundException("Empleado no encontrado"));
    }

    private void ensureNotLastManager(Long companyId) {
        if (memberships.countActiveManagers(companyId) <= 1) {
            throw new ConflictException("La empresa debe tener al menos un encargado activo.");
        }
    }

    private void checkCodeFree(Long companyId, String code, Long excludeMembershipId) {
        if (code != null && profiles.codeTaken(companyId, code, excludeMembershipId)) {
            throw new ConflictException("El código de empleado ya está en uso.");
        }
    }

    private boolean namesEditable(User user) {
        return memberships.countByUser(user.getId()) <= 1;
    }

    private EmployeeResponse toResponse(Membership m, EmployeeProfile p) {
        User u = m.getUser();
        EmployeeStatus status = !m.isActive() ? EmployeeStatus.INACTIVE
                : !u.hasPassword() ? EmployeeStatus.INVITED : EmployeeStatus.ACTIVE;
        return new EmployeeResponse(m.getId(), u.getId(), u.getEmail(), u.getFirstName(), u.getLastName(),
                m.getRole(), status,
                p == null ? null : p.getEmployeeCode(), p == null ? null : p.getPosition(),
                p == null ? null : p.getPhone(), p == null ? null : p.getHireDate(),
                p == null ? null : p.getWeeklyHours(), p == null ? null : p.getNotes(),
                m.getCreatedAt(), namesEditable(u));
    }

    private static void apply(EmployeeProfile p, WorkData w) {
        p.update(w.employeeCode(), w.position(), w.phone(), w.hireDate(), w.weeklyHours(), w.notes());
    }

    private static WorkData normalize(WorkData w) {
        if (w == null) return new WorkData(null, null, null, null, null, null);
        return new WorkData(trim(w.employeeCode()), trim(w.position()), trim(w.phone()), w.hireDate(),
                w.weeklyHours(), trim(w.notes()));
    }

    private static String trim(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static void diff(Map<String, Object> changes, String field, Object before, Object after) {
        boolean equal = before instanceof java.math.BigDecimal b && after instanceof java.math.BigDecimal a
                ? b.compareTo(a) == 0 : Objects.equals(before, after);
        if (!equal) changes.put(field, after == null ? "—" : after.toString());
    }
}
