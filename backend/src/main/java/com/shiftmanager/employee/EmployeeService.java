package com.shiftmanager.employee;

import com.shiftmanager.audit.AuditService;
import com.shiftmanager.auth.User;
import com.shiftmanager.auth.UserRepository;
import com.shiftmanager.branch.Branch;
import com.shiftmanager.branch.BranchAssignment;
import com.shiftmanager.branch.BranchAssignmentRepository;
import com.shiftmanager.branch.BranchDtos.AssignmentResponse;
import com.shiftmanager.branch.BranchDtos.TransferRequest;
import com.shiftmanager.branch.BranchService;
import com.shiftmanager.common.error.ConflictException;
import com.shiftmanager.common.error.ForbiddenException;
import com.shiftmanager.common.error.InvalidRequestException;
import com.shiftmanager.common.error.NotFoundException;
import com.shiftmanager.common.security.AppProperties;
import com.shiftmanager.common.security.CurrentUser;
import com.shiftmanager.company.Company;
import com.shiftmanager.company.CompanyRepository;
import com.shiftmanager.employee.EmployeeDtos.*;
import com.shiftmanager.notification.EmailNotifier.InvitationIssued;
import com.shiftmanager.notification.Mailer;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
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
    private final AppProperties props;
    private final BranchService branches;
    private final BranchAssignmentRepository assignments;
    private final ApplicationEventPublisher events;
    private final com.shiftmanager.notification.MailQuota quota;
    private final Mailer mailer;

    public EmployeeService(MembershipRepository memberships, EmployeeProfileRepository profiles,
                           InvitationRepository invitations, UserRepository users, CompanyRepository companies,
                           AuditService audit, AppProperties props,
                           BranchService branches, BranchAssignmentRepository assignments,
                           ApplicationEventPublisher events, Mailer mailer, com.shiftmanager.notification.MailQuota quota) {
        this.quota = quota;
        this.events = events;
        this.mailer = mailer;
        this.memberships = memberships;
        this.profiles = profiles;
        this.invitations = invitations;
        this.users = users;
        this.companies = companies;
        this.audit = audit;
        this.props = props;
        this.branches = branches;
        this.assignments = assignments;
    }

    // ------------------------------------------------------------------ consultas

    @Transactional(readOnly = true)
    public List<EmployeeResponse> list(CurrentUser cu, boolean includeInactive) {
        Map<Long, EmployeeProfile> byMembership = profiles.findByCompanyId(cu.companyId()).stream()
                .collect(Collectors.toMap(p -> p.getMembership().getId(), Function.identity()));
        Map<Long, BranchAssignment> current = assignments.findCurrentByCompany(cu.companyId()).stream()
                .collect(Collectors.toMap(a -> a.getMembership().getId(), Function.identity()));
        Set<Long> several = memberships.findUsersInSeveralCompanies(cu.companyId());
        return memberships.findByCompany(cu.companyId()).stream()
                .filter(m -> includeInactive || m.isActive())
                .map(m -> toResponse(m, byMembership.get(m.getId()), current.get(m.getId()), !several.contains(m.getUser().getId())))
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
        return audit.history(cu.companyId(), ENTITY, id).stream()
                .map(e -> new HistoryEntry(e.at(), e.action(), e.actorName(), e.details()))
                .toList();
    }

    // ------------------------------------------------------------------ alta

    @Transactional
    public CreateEmployeeResponse create(CurrentUser cu, CreateEmployeeRequest req) {
        return create(cu, req, false);
    }

    /** Alta de quien ya pidió sumarse desde su propia cuenta: entra sin invitación. */
    @Transactional
    public CreateEmployeeResponse createAccepted(CurrentUser cu, CreateEmployeeRequest req) {
        return create(cu, req, true);
    }

    private CreateEmployeeResponse create(CurrentUser cu, CreateEmployeeRequest req, boolean accepted) {
        Company company = companies.findById(cu.companyId()).orElseThrow(() -> new NotFoundException("Empresa no encontrada"));
        Role role = req.role() == null ? Role.EMPLOYEE : req.role();
        checkCanGrant(cu, role);
        WorkData work = normalize(req.work());
        Branch branch = branches.resolve(cu.companyId(), req.branchId());
        if (!branch.isActive()) throw new ConflictException("La sucursal está desactivada.");
        checkCodeFree(cu.companyId(), work.employeeCode(), null);

        User user = users.findByEmail(req.email()).orElse(null);
        if (user != null && memberships.existsByCompanyIdAndUserId(cu.companyId(), user.getId())) {
            throw new ConflictException("Esa persona ya pertenece a la empresa. Si está dada de baja, reactivala.");
        }
        if (user == null) {
            user = users.save(new User(req.email(), null, req.firstName(), req.lastName()));
        }
        Membership m = memberships.save(new Membership(company, user, role));
        if (accepted) m.accept(Instant.now());
        EmployeeProfile profile = new EmployeeProfile(m);
        apply(profile, work);
        profiles.save(profile);
        LocalDate today = LocalDate.now(java.time.ZoneId.of(company.getTimeZone()));
        LocalDate start = work.hireDate() != null && work.hireDate().isBefore(today) ? work.hireDate() : today;
        BranchAssignment assignment = branches.assignInitial(cu.userId(), m, branch, start);

        // También quien ya tiene cuenta debe aceptar con el enlace: pudo crearla otra persona con ese correo.
        InvitationLink link = accepted ? null : issueInvitation(cu, m);

        Map<String, Object> details = new HashMap<>();
        details.put("email", user.getEmail());
        details.put("role", role.name());
        details.put("existingAccount", user.hasAccount());
        details.put("branch", branch.getName());
        audit.record(cu.companyId(), cu.userId(), "EMPLOYEE_CREATED", ENTITY, m.getId(), details);
        return new CreateEmployeeResponse(toResponse(m, profile, assignment, namesEditable(user)), link);
    }

    // ------------------------------------------------------------------ modificación

    @Transactional
    public EmployeeResponse update(CurrentUser cu, Long id, UpdateEmployeeRequest req) {
        memberships.lock(id); // en fila con el traspaso del rol de dueño
        Membership m = find(cu, id);
        checkCanAdminister(cu, m);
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
            checkCanGrant(cu, req.role());
            if (m.getRole().manages() && m.isActive()) ensureNotLastManager(cu.companyId());
            if (m.getId().equals(cu.membershipId())) {
                throw new ConflictException("No podés cambiar tu propio rol.");
            }
            changes.put("role", m.getRole() + " → " + req.role());
            boolean promoted = !m.getRole().manages() && req.role().manages();
            m.setRole(req.role());
            if (promoted) events.publishEvent(new EmployeePromoted(cu, id));
        }
        diff(changes, "employeeCode", profile.getEmployeeCode(), work.employeeCode());
        diff(changes, "position", profile.getPosition(), work.position());
        diff(changes, "phone", profile.getPhone(), work.phone());
        diff(changes, "hireDate", profile.getHireDate(), work.hireDate());
        diff(changes, "weeklyHours", profile.getWeeklyHours(), work.weeklyHours());
        diff(changes, "notes", profile.getNotes(), work.notes());
        diff(changes, "staffType", profile.getStaffType(), work.type());
        apply(profile, work);

        if (!changes.isEmpty()) {
            audit.record(cu.companyId(), cu.userId(), "EMPLOYEE_UPDATED", ENTITY, id, changes);
        }
        return toResponse(m, profile);
    }

    @Transactional
    public EmployeeResponse deactivate(CurrentUser cu, Long id) {
        memberships.lock(id);
        Membership m = find(cu, id);
        if (m.getId().equals(cu.membershipId())) throw new ConflictException("No podés darte de baja a vos mismo.");
        if (!m.isActive()) throw new ConflictException("El empleado ya está dado de baja.");
        checkCanAdminister(cu, m);
        if (m.getRole().manages()) ensureNotLastManager(cu.companyId());
        m.setActive(false);
        Instant now = Instant.now();
        invitations.findOpenByMembership(id).forEach(i -> i.revoke(now));
        audit.record(cu.companyId(), cu.userId(), "EMPLOYEE_DEACTIVATED", ENTITY, id, null);
        events.publishEvent(new EmployeeDeactivated(cu, id));
        return get(cu, id);
    }

    @Transactional
    public EmployeeResponse activate(CurrentUser cu, Long id) {
        Membership m = find(cu, id);
        if (m.isActive()) throw new ConflictException("El empleado ya está activo.");
        checkCanAdminister(cu, m);
        m.setActive(true);
        audit.record(cu.companyId(), cu.userId(), "EMPLOYEE_ACTIVATED", ENTITY, id, null);
        return get(cu, id);
    }

    @Transactional
    public InvitationLink resendInvitation(CurrentUser cu, Long id) {
        Membership m = find(cu, id);
        if (!m.isActive()) throw new ConflictException("Reactivá al empleado antes de invitarlo.");
        checkCanAdminister(cu, m);
        if (m.isAccepted()) throw new ConflictException("Esta persona ya aceptó la invitación.");
        InvitationLink link = issueInvitation(cu, m);
        audit.record(cu.companyId(), cu.userId(), "INVITATION_RESENT", ENTITY, id, null);
        return link;
    }

    /** Correo mal escrito al invitar: se corrige sin perder la ficha ni los turnos ya cargados, y sale una invitación nueva. */
    @Transactional
    public InvitationLink changeInvitedEmail(CurrentUser cu, Long id, String newEmail) {
        memberships.lock(id);
        Membership m = find(cu, id);
        if (!m.isActive()) throw new ConflictException("Reactivá al empleado antes de invitarlo.");
        checkCanAdminister(cu, m);
        if (m.isAccepted()) throw new ConflictException("Esta persona ya aceptó la invitación: su correo lo administra su cuenta.");
        User old = m.getUser();
        String before = old.getEmail(), email = newEmail.trim().toLowerCase();
        if (email.equals(before)) throw new InvalidRequestException("Ese ya es su correo.");
        User target = users.findByEmail(email).orElse(null);
        if (target != null && memberships.existsByCompanyIdAndUserId(cu.companyId(), target.getId())) {
            throw new ConflictException("Ya hay una persona de la empresa con ese correo.");
        }
        if (target == null && !old.hasAccount() && !old.isEmailVerified() && namesEditable(old)) {
            old.correctEmail(email); // solo existe por esta invitación
        } else {
            // El correo anterior es la cuenta de otra persona (o el nuevo ya tiene cuenta): la ficha pasa al usuario correcto
            m.reassign(target != null ? target : users.save(new User(email, null, old.getFirstName(), old.getLastName())));
        }
        InvitationLink link = issueInvitation(cu, m);
        audit.record(cu.companyId(), cu.userId(), "EMPLOYEE_UPDATED", ENTITY, id, Map.of("email", before + " → " + email));
        return link;
    }

    /** El rol de dueño no se da ni se quita desde acá (ver AccountService.transferOwnership); el de encargado solo lo da el dueño. */
    private static void checkCanGrant(CurrentUser cu, Role role) {
        if (role == Role.OWNER) throw new ForbiddenException("El rol de dueño no se asigna acá: lo pasa el dueño desde «Empresa».");
        if (role == Role.MANAGER && !cu.isOwner()) {
            throw new ForbiddenException("Solo el dueño de la empresa puede dar el rol de encargado.");
        }
    }

    /** Las cuentas de encargados solo las administra el dueño; la del dueño no la modifica nadie más. */
    static void checkCanAdminister(CurrentUser cu, Membership m) {
        if (m.isErased()) throw new ConflictException("Los datos de esta persona ya se borraron. Si vuelve a trabajar, cargala de nuevo.");
        if (m.getRole() == Role.OWNER && !m.getId().equals(cu.membershipId())) {
            throw new ForbiddenException("La cuenta del dueño de la empresa no se puede modificar.");
        }
        if (m.getRole() == Role.MANAGER && !cu.isOwner()) {
            throw new ForbiddenException("Solo el dueño de la empresa puede modificar o dar de baja a un encargado.");
        }
    }

    // ------------------------------------------------------------------ sucursal (rotaciones)

    @Transactional
    public EmployeeResponse transfer(CurrentUser cu, Long id, TransferRequest req) {
        Membership m = find(cu, id);
        if (!m.isActive()) throw new ConflictException("Reactivá al empleado antes de trasladarlo.");
        checkCanAdminister(cu, m);
        memberships.lock(m.getId());
        branches.transfer(cu, m, req.branchId(), req.startDate());
        return get(cu, id);
    }

    @Transactional
    public EmployeeResponse cancelTransfer(CurrentUser cu, Long id) {
        Membership m = find(cu, id);
        checkCanAdminister(cu, m);
        memberships.lock(m.getId());
        branches.cancelTransfer(cu, m);
        return get(cu, id);
    }

    @Transactional(readOnly = true)
    public List<AssignmentResponse> branchHistory(CurrentUser cu, Long id) {
        find(cu, id);
        return assignments.findHistory(id).stream().map(AssignmentResponse::from).toList();
    }

    // ------------------------------------------------------------------ helpers

    /**
     * Soporte de la plataforma: reemite las invitaciones vencidas sin aceptar y las manda por correo (las que se puede:
     * mismos topes). El enlace no se devuelve (quien lo pide no debe verlo); lo audita quien llama.
     */
    @Transactional
    public int resendExpiredInvitations(Long companyId, Long actorUserId) {
        List<Membership> pending = invitations.findExpiredPending(companyId, Instant.now());
        int sent = 0;
        for (Membership m : pending) {
            if (checkMail(m) != null) continue; // sin correo no serviría: nadie vería el enlace nuevo
            issueInvitation(m, actorUserId, "Tu encargado", null);
            sent++;
        }
        return sent;
    }

    private InvitationLink issueInvitation(CurrentUser cu, Membership m) {
        String inviter = users.findById(cu.userId()).map(x -> x.getFirstName() + " " + x.getLastName()).orElse("Tu encargado");
        return issueInvitation(m, cu.userId(), inviter, checkMail(m));
    }

    /** ¿Puede salir por correo? (null = sí, y queda contada en los topes del día). */
    private NotEmailed checkMail(Membership m) {
        if (!mailer.enabled()) return NotEmailed.MAIL_OFF;
        Long companyId = m.getCompany().getId();
        if (!memberships.ownerEmailVerified(companyId)) return NotEmailed.OWNER_UNVERIFIED;
        return quota.take(com.shiftmanager.notification.MailQuota.Kind.INVITATION, companyId, m.getUser().getEmail())
                ? null : NotEmailed.DAILY_LIMIT;
    }

    private InvitationLink issueInvitation(Membership m, Long actorUserId, String inviter, NotEmailed notEmailed) {
        Instant now = Instant.now();
        invitations.findOpenByMembership(m.getId()).forEach(i -> i.revoke(now));
        String token = InvitationTokens.newToken();
        Instant expires = now.plus(props.invitationTtlDays(), ChronoUnit.DAYS);
        Invitation inv = new Invitation(m, InvitationTokens.hash(token), expires, actorUserId);
        String base = props.frontendUrl().replaceAll("/+$", "");
        String url = base + "/invite/" + token;
        // El enlace se muestra siempre (para compartirlo a mano); si se puede, además sale por correo al terminar la
        // transacción, con un token propio que quien invita no ve
        if (notEmailed == null) {
            String mailToken = InvitationTokens.newToken();
            inv.setMailTokenHash(InvitationTokens.hash(mailToken));
            User u = m.getUser();
            events.publishEvent(new InvitationIssued(u.getEmail(), u.getFirstName(), m.getCompany().getName(), inviter,
                    base + "/invite/" + mailToken, expires, java.time.ZoneId.of(m.getCompany().getTimeZone())));
        }
        invitations.save(inv);
        return new InvitationLink(url, expires, notEmailed == null, notEmailed);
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
        return toResponse(m, p, assignments.findCurrent(m.getId()).orElse(null), namesEditable(m.getUser()));
    }

    private EmployeeResponse toResponse(Membership m, EmployeeProfile p, BranchAssignment a, boolean namesEditable) {
        User u = m.getUser();
        EmployeeStatus status = !m.isActive() ? EmployeeStatus.INACTIVE
                : !m.isAccepted() ? EmployeeStatus.INVITED : EmployeeStatus.ACTIVE;
        return new EmployeeResponse(m.getId(), u.getId(), u.getEmail(), u.getFirstName(), u.getLastName(),
                m.getRole(), status,
                p == null ? null : p.getEmployeeCode(), p == null ? null : p.getPosition(),
                p == null ? null : p.getPhone(), p == null ? null : p.getHireDate(),
                p == null ? null : p.getWeeklyHours(), p == null ? null : p.getNotes(),
                m.getCreatedAt(), namesEditable,
                a == null ? null : a.getBranch().getId(), a == null ? null : a.getBranch().getName(),
                p != null && p.isFloater(), p == null ? StaffType.REGULAR : p.getStaffType(),
                m.getErasureRequestedAt(), m.isErased());
    }

    private static void apply(EmployeeProfile p, WorkData w) {
        p.update(w.employeeCode(), w.position(), w.phone(), w.hireDate(), w.weeklyHours(), w.notes(),
                w.type());
    }

    private static WorkData normalize(WorkData w) {
        if (w == null) return new WorkData(null, null, null, null, null, null, false, StaffType.REGULAR);
        return new WorkData(trim(w.employeeCode()), trim(w.position()), trim(w.phone()), w.hireDate(),
                w.weeklyHours(), trim(w.notes()), w.type() == StaffType.FLOATER, w.type());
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
