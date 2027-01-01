package com.shiftmanager.branch;

import com.shiftmanager.audit.AuditService;
import com.shiftmanager.branch.BranchDtos.*;
import com.shiftmanager.common.error.ConflictException;
import com.shiftmanager.common.error.NotFoundException;
import com.shiftmanager.common.security.CurrentUser;
import com.shiftmanager.company.CompanyRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Horario de apertura de las sucursales y los predefinidos de la empresa. Los turnos lo respetan en ShiftService.apply. */
@Service
public class OpeningHoursService {
    private final BranchService branches;
    private final OpeningTemplateRepository templates;
    private final AuditService audit;
    private final CompanyRepository companies;

    public OpeningHoursService(BranchService branches, OpeningTemplateRepository templates, AuditService audit,
                               CompanyRepository companies) {
        this.companies = companies;
        this.branches = branches;
        this.templates = templates;
        this.audit = audit;
    }

    /** Pone el mismo horario en una o varias sucursales (plan null = quitarlo). Vale desde hoy: los días pasados conservan el que tenían. */
    @Transactional
    public List<BranchResponse> apply(CurrentUser cu, OpeningHoursRequest req) {
        if (req.plan() != null) req.plan().check();
        LocalDate today = LocalDate.now(ZoneId.of(companies.findById(cu.companyId()).orElseThrow().getTimeZone()));
        List<Long> ids = req.branchIds().stream().distinct().toList();
        for (Long id : ids) {
            Branch b = branches.find(cu.companyId(), id);
            if (Objects.equals(b.getOpeningHours(), req.plan())) continue;
            String before = b.getOpeningHours() == null ? "sin horario" : b.getOpeningHours().summary();
            b.changeOpeningHours(req.plan(), today);
            audit.record(cu.companyId(), cu.userId(), "BRANCH_HOURS_UPDATED", BranchService.ENTITY, id,
                    Map.of("before", before, "after", req.plan() == null ? "sin horario" : req.plan().summary()));
        }
        return ids.stream().map(id -> branches.get(cu, id)).toList();
    }

    @Transactional(readOnly = true)
    public List<OpeningTemplateResponse> templates(CurrentUser cu) {
        return templates.findByCompanyIdOrderByNameAsc(cu.companyId()).stream().map(OpeningTemplateResponse::from).toList();
    }

    @Transactional
    public OpeningTemplateResponse create(CurrentUser cu, OpeningTemplateRequest req) {
        checkName(cu, req.name(), null);
        req.plan().check();
        OpeningTemplate t = templates.save(new OpeningTemplate(cu.companyId(), req.name(), req.plan()));
        record(cu, "OPENING_TEMPLATE_CREATED", t);
        applyTo(cu, req);
        return OpeningTemplateResponse.from(t);
    }

    @Transactional
    public OpeningTemplateResponse update(CurrentUser cu, Long id, OpeningTemplateRequest req) {
        OpeningTemplate t = find(cu, id);
        checkName(cu, req.name(), id);
        req.plan().check();
        t.update(req.name(), req.plan());
        record(cu, "OPENING_TEMPLATE_UPDATED", t);
        applyTo(cu, req);
        return OpeningTemplateResponse.from(t);
    }

    private void applyTo(CurrentUser cu, OpeningTemplateRequest req) {
        if (req.branchIds() != null && !req.branchIds().isEmpty()) apply(cu, new OpeningHoursRequest(req.branchIds(), req.plan()));
    }

    /** Se borra de verdad: las sucursales guardan su propia copia y no dependen del predefinido. */
    @Transactional
    public void delete(CurrentUser cu, Long id) {
        OpeningTemplate t = find(cu, id);
        record(cu, "OPENING_TEMPLATE_DELETED", t);
        templates.delete(t);
    }

    private void record(CurrentUser cu, String action, OpeningTemplate t) {
        audit.record(cu.companyId(), cu.userId(), action, "OpeningTemplate", t.getId(),
                Map.of("name", t.getName(), "after", t.getPlan().summary()));
    }

    private void checkName(CurrentUser cu, String name, Long excludeId) {
        templates.findByCompanyIdAndNameIgnoreCase(cu.companyId(), name.trim())
                .filter(t -> !t.getId().equals(excludeId))
                .ifPresent(t -> { throw new ConflictException("Ya existe un horario predefinido con ese nombre."); });
    }

    private OpeningTemplate find(CurrentUser cu, Long id) {
        return templates.findByIdAndCompanyId(id, cu.companyId())
                .orElseThrow(() -> new NotFoundException("Horario predefinido no encontrado"));
    }
}
