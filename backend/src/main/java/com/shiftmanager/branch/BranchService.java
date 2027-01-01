package com.shiftmanager.branch;

import com.shiftmanager.audit.AuditService;
import com.shiftmanager.audit.AuditService.AuditEntry;
import com.shiftmanager.branch.BranchDtos.*;
import com.shiftmanager.common.error.ConflictException;
import com.shiftmanager.common.error.InvalidRequestException;
import com.shiftmanager.common.error.NotFoundException;
import com.shiftmanager.common.security.CurrentUser;
import com.shiftmanager.employee.Membership;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Sucursales de la empresa y la sucursal base de cada empleado (con historial de traslados). */
@Service
public class BranchService {
    public static final String ENTITY = "Branch";
    public static final String DEFAULT_NAME = "Sucursal principal";

    private final BranchRepository branches;
    private final BranchAssignmentRepository assignments;
    private final AuditService audit;
    private final SpecialHoursRepository specials;
    private final com.shiftmanager.company.CompanyRepository companies;
    private static final java.time.format.DateTimeFormatter DAY = java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy");

    public BranchService(BranchRepository branches, BranchAssignmentRepository assignments, AuditService audit,
                         SpecialHoursRepository specials, com.shiftmanager.company.CompanyRepository companies) {
        this.companies = companies;
        this.specials = specials;
        this.branches = branches;
        this.assignments = assignments;
        this.audit = audit;
    }

    // ------------------------------------------------------------------ sucursales

    @Transactional(readOnly = true)
    public List<BranchResponse> list(CurrentUser cu) {
        return branches.findByCompanyIdOrderByActiveDescNameAsc(cu.companyId()).stream()
                .map(b -> BranchResponse.from(b, assignments.countActiveCurrent(b.getId())))
                .toList();
    }

    @Transactional(readOnly = true)
    public BranchResponse get(CurrentUser cu, Long id) {
        Branch b = find(cu.companyId(), id);
        return BranchResponse.from(b, assignments.countActiveCurrent(id));
    }

    @Transactional
    public Branch createDefault(Long companyId) {
        return branches.save(new Branch(companyId, DEFAULT_NAME, null));
    }

    @Transactional
    public BranchResponse create(CurrentUser cu, BranchRequest req) {
        if (branches.nameTaken(cu.companyId(), req.name().trim(), null)) {
            throw new ConflictException("Ya existe una sucursal con ese nombre.");
        }
        Branch b = new Branch(cu.companyId(), req.name(), req.address());
        if (req.minStaff() != null) b.setMinStaff(req.minStaff());
        branches.save(b);
        b.setSpecialSeasons(SpecialHours.seasonsOf(specials.findByCompanyIdOrderByIdAsc(cu.companyId()), b.getId()));
        audit.record(cu.companyId(), cu.userId(), "BRANCH_CREATED", ENTITY, b.getId(), Map.of("name", b.getName()));
        return get(cu, b.getId());
    }

    @Transactional
    public BranchResponse update(CurrentUser cu, Long id, BranchRequest req) {
        Branch b = find(cu.companyId(), id);
        if (branches.nameTaken(cu.companyId(), req.name().trim(), id)) {
            throw new ConflictException("Ya existe una sucursal con ese nombre.");
        }
        String before = b.getName();
        b.update(req.name(), req.address());
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("name", before.equals(b.getName()) ? b.getName() : before + " → " + b.getName());
        details.put("address", b.getAddress() == null ? "—" : b.getAddress());
        if (req.minStaff() != null && req.minStaff() != b.getMinStaff()) {
            details.put("minStaff", b.getMinStaff() + " → " + req.minStaff());
            b.setMinStaff(req.minStaff());
        }
        audit.record(cu.companyId(), cu.userId(), "BRANCH_UPDATED", ENTITY, id, details);
        return get(cu, id);
    }

    @Transactional
    public BranchResponse setActive(CurrentUser cu, Long id, boolean active) {
        Branch b = find(cu.companyId(), id);
        if (b.isActive() == active) return get(cu, id);
        if (!active) {
            if (assignments.countActiveCurrent(id) > 0) {
                throw new ConflictException("Trasladá a su personal antes de desactivar la sucursal.");
            }
            if (assignments.countActiveFrom(id, today(cu.companyId())) > 0) {
                throw new ConflictException("Todavía hay personal en esta sucursal: su traslado está programado para más adelante.");
            }
            if (branches.findByCompanyIdAndActiveTrueOrderByNameAsc(cu.companyId()).size() <= 1) {
                throw new ConflictException("La empresa debe tener al menos una sucursal activa.");
            }
        }
        b.setActive(active);
        audit.record(cu.companyId(), cu.userId(), active ? "BRANCH_ACTIVATED" : "BRANCH_DEACTIVATED", ENTITY, id, null);
        return get(cu, id);
    }

    @Transactional(readOnly = true)
    public List<AuditEntry> history(CurrentUser cu, Long id) {
        find(cu.companyId(), id);
        return audit.history(cu.companyId(), ENTITY, id);
    }

    public Branch find(Long companyId, Long id) {
        return branches.findByIdAndCompanyId(id, companyId)
                .orElseThrow(() -> new NotFoundException("Sucursal no encontrada"));
    }

    /** La sucursal indicada, o la única activa si no se indicó ninguna. */
    public Branch resolve(Long companyId, Long branchId) {
        if (branchId != null) return find(companyId, branchId);
        List<Branch> active = branches.findByCompanyIdAndActiveTrueOrderByNameAsc(companyId);
        if (active.size() == 1) return active.getFirst();
        throw new InvalidRequestException("Indicá la sucursal.");
    }

    /** Sucursal base de la persona en esa fecha (o la vigente si no hay asignación que la cubra). */
    @Transactional(readOnly = true)
    public Branch branchOn(Long membershipId, LocalDate date) {
        List<BranchAssignment> history = assignments.findHistory(membershipId);
        return history.stream().filter(a -> a.covers(date, date)).findFirst()
                .or(() -> history.stream().filter(a -> a.getEndDate() == null).findFirst())
                .map(BranchAssignment::getBranch).orElse(null);
    }

    // ------------------------------------------------------------------ asignaciones y traslados

    /** Primera asignación de un empleado nuevo. */
    @Transactional
    public BranchAssignment assignInitial(Long actorId, Membership m, Branch b, LocalDate start) {
        if (!b.isActive()) throw new ConflictException("La sucursal está desactivada.");
        return assignments.save(new BranchAssignment(m, b, start, actorId));
    }

    /** Traslado (rotación): cierra la asignación vigente el día anterior y abre la nueva. */
    @Transactional
    public BranchAssignment transfer(CurrentUser cu, Membership m, Long branchId, LocalDate start) {
        Branch target = find(cu.companyId(), branchId);
        if (!target.isActive()) throw new ConflictException("La sucursal está desactivada.");
        LocalDate today = today(cu.companyId());
        if (start.isAfter(today.plusYears(1))) {
            throw new InvalidRequestException("El traslado puede programarse hasta un año adelante: revisá la fecha.");
        }
        var current = assignments.findCurrent(m.getId()).orElse(null);
        String who = m.getUser().getFirstName() + " " + m.getUser().getLastName();
        if (current != null) {
            boolean scheduled = current.getStartDate().isAfter(today);
            String cancelFirst = " ya tiene un traslado a " + current.getBranch().getName() + " programado para el "
                    + current.getStartDate().format(DAY) + ". Para cambiarlo, cancelalo antes en su ficha, en «Sucursales».";
            if (current.getBranch().getId().equals(target.getId())) {
                if (scheduled) throw new ConflictException(who + cancelFirst);
                throw new ConflictException(who + " ya pertenece a " + target.getName() + ".");
            }
            if (!start.isAfter(current.getStartDate())) {
                throw new InvalidRequestException(scheduled ? who + cancelFirst
                        : "El traslado debe ser posterior al " + current.getStartDate().format(DAY) + ", cuando entró a " + current.getBranch().getName() + ".");
            }
            current.close(start.minusDays(1));
            assignments.flush(); // libera el índice único de la asignación vigente
        }
        BranchAssignment next = assignments.save(new BranchAssignment(m, target, start, cu.userId()));

        Map<String, Object> details = new LinkedHashMap<>();
        details.put("employee", who);
        details.put("from", current == null ? "—" : current.getBranch().getName());
        details.put("to", target.getName());
        details.put("startDate", start.toString());
        audit.record(cu.companyId(), cu.userId(), "EMPLOYEE_TRANSFERRED", "Membership", m.getId(), details);
        audit.record(cu.companyId(), cu.userId(), "EMPLOYEE_TRANSFERRED_IN", ENTITY, target.getId(), details);
        if (current != null) {
            audit.record(cu.companyId(), cu.userId(), "EMPLOYEE_TRANSFERRED_OUT", ENTITY, current.getBranch().getId(), details);
        }
        return next;
    }

    /** Cancela el último traslado si no empezó, o si empezó hoy (recién cargado por error): vuelve a regir la asignación anterior. */
    @Transactional
    public void cancelTransfer(CurrentUser cu, Membership m) {
        List<BranchAssignment> history = assignments.findHistory(m.getId());
        if (history.size() < 2) throw new ConflictException("No hay ningún traslado para cancelar.");
        BranchAssignment last = history.get(0), previous = history.get(1);
        if (last.getStartDate().isBefore(today(cu.companyId()))) {
            throw new ConflictException("Ese traslado ya empezó: para revertirlo, cargá un traslado nuevo.");
        }
        if (!previous.getBranch().isActive()) {
            throw new ConflictException("Reactivá " + previous.getBranch().getName() + " antes de cancelar el traslado.");
        }
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("employee", m.getUser().getFirstName() + " " + m.getUser().getLastName());
        details.put("from", previous.getBranch().getName());
        details.put("to", last.getBranch().getName());
        details.put("startDate", last.getStartDate().toString());
        assignments.delete(last); // no llegó a regir; queda en el historial
        assignments.flush(); // libera el índice único de la asignación vigente
        previous.reopen();
        audit.record(cu.companyId(), cu.userId(), "TRANSFER_CANCELLED", "Membership", m.getId(), details);
        audit.record(cu.companyId(), cu.userId(), "TRANSFER_CANCELLED", ENTITY, last.getBranch().getId(), details);
        audit.record(cu.companyId(), cu.userId(), "TRANSFER_CANCELLED", ENTITY, previous.getBranch().getId(), details);
    }

    private LocalDate today(Long companyId) {
        return LocalDate.now(java.time.ZoneId.of(companies.findById(companyId).orElseThrow().getTimeZone()));
    }
}
