package com.shiftmanager.branch;

import com.shiftmanager.audit.AuditService;
import com.shiftmanager.branch.BranchDtos.SpecialHoursRequest;
import com.shiftmanager.branch.BranchDtos.SpecialHoursResponse;
import com.shiftmanager.branch.OpeningPlan.Season;
import com.shiftmanager.common.error.ConflictException;
import com.shiftmanager.common.error.InvalidRequestException;
import com.shiftmanager.common.error.NotFoundException;
import com.shiftmanager.common.security.CurrentUser;
import com.shiftmanager.company.CompanyRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

/**
 * Temporadas y días festivos de la empresa. Cada cambio se vuelca en las sucursales donde rige
 * ({@code branches.special_seasons}) y vale desde hoy: los días pasados conservan el horario que tenían.
 */
@Service
public class SpecialHoursService {
    private final SpecialHoursRepository specials;
    private final BranchRepository branches;
    private final CompanyRepository companies;
    private final AuditService audit;

    public SpecialHoursService(SpecialHoursRepository specials, BranchRepository branches, CompanyRepository companies, AuditService audit) {
        this.specials = specials;
        this.branches = branches;
        this.companies = companies;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<SpecialHoursResponse> list(CurrentUser cu) {
        return specials.findByCompanyIdOrderByIdAsc(cu.companyId()).stream().map(SpecialHoursResponse::from).toList();
    }

    @Transactional
    public SpecialHoursResponse create(CurrentUser cu, SpecialHoursRequest req) {
        return save(cu, new SpecialHours(cu.companyId()), req, "SPECIAL_HOURS_CREATED");
    }

    @Transactional
    public SpecialHoursResponse update(CurrentUser cu, Long id, SpecialHoursRequest req) {
        return save(cu, find(cu, id), req, "SPECIAL_HOURS_UPDATED");
    }

    @Transactional
    public void delete(CurrentUser cu, Long id) {
        SpecialHours x = find(cu, id);
        record(cu, "SPECIAL_HOURS_DELETED", x);
        specials.delete(x);
        refresh(cu);
    }

    private SpecialHoursResponse save(CurrentUser cu, SpecialHours x, SpecialHoursRequest req, String action) {
        specials.findByCompanyIdAndNameIgnoreCase(cu.companyId(), req.name().trim())
                .filter(o -> !o.getId().equals(x.getId()))
                .ifPresent(o -> { throw new ConflictException("Ya hay una temporada, festivo o cierre con ese nombre."); });
        boolean closed = req.kind() == SpecialHours.Kind.CLOSED;
        if (!closed && (req.kind() == SpecialHours.Kind.SEASON ? req.dates().size() != 1 : req.dates().stream().anyMatch(d -> !d.from().equals(d.to())))) {
            throw new InvalidRequestException("Una temporada lleva un período; un festivo, días sueltos.");
        }
        if (closed && req.week().stream().anyMatch(java.util.Objects::nonNull)) {
            throw new InvalidRequestException("Un cierre no lleva horario.");
        }
        List<Long> ids = req.branchIds() == null ? null : req.branchIds().stream().distinct().toList();
        if (ids != null) {
            for (Long id : ids) {
                branches.findByIdAndCompanyId(id, cu.companyId()).orElseThrow(() -> new NotFoundException("Sucursal no encontrada"));
            }
        }
        x.update(req.name(), req.kind(), req.dates(), req.week(), ids, req.year());
        x.seasons().forEach(closed ? Season::checkDates : Season::check);
        specials.save(x);
        record(cu, action, x);
        refresh(cu);
        return SpecialHoursResponse.from(x);
    }

    /** Vuelca las temporadas y festivos vigentes en cada sucursal; solo toca las que cambian. */
    private void refresh(CurrentUser cu) {
        LocalDate today = LocalDate.now(ZoneId.of(companies.findById(cu.companyId()).orElseThrow().getTimeZone()));
        List<SpecialHours> all = specials.findByCompanyIdOrderByIdAsc(cu.companyId());
        for (Branch b : branches.findByCompanyIdOrderByActiveDescNameAsc(cu.companyId())) {
            List<Season> next = SpecialHours.seasonsOf(all, b.getId());
            if (next.equals(b.getSpecialSeasons())) continue;
            OpeningPlan before = b.effectiveOpening();
            b.changeSpecialSeasons(next, today);
            OpeningPlan after = b.effectiveOpening();
            if (!java.util.Objects.equals(before, after)) {
                audit.record(cu.companyId(), cu.userId(), "BRANCH_HOURS_UPDATED", BranchService.ENTITY, b.getId(),
                        Map.of("before", summary(before), "after", summary(after)));
            }
        }
    }

    private static String summary(OpeningPlan p) { return p == null ? "sin horario" : p.summary(); }

    private void record(CurrentUser cu, String action, SpecialHours x) {
        audit.record(cu.companyId(), cu.userId(), action, "SpecialHours", x.getId(), Map.of("name", x.getName()));
    }

    private SpecialHours find(CurrentUser cu, Long id) {
        return specials.findByIdAndCompanyId(id, cu.companyId())
                .orElseThrow(() -> new NotFoundException("Temporada o festivo no encontrado"));
    }
}
