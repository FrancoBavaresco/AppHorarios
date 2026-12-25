package com.shiftmanager.company;

import com.shiftmanager.audit.AuditService;
import com.shiftmanager.common.error.NotFoundException;
import com.shiftmanager.common.security.CurrentUser;
import com.shiftmanager.company.CompanyDtos.UpdateCompanyRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

@Service
public class CompanyService {
    private final CompanyRepository companies;
    private final AuditService audit;
    private final JdbcTemplate db;

    public CompanyService(CompanyRepository companies, AuditService audit, JdbcTemplate db) {
        this.db = db;
        this.companies = companies;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public Company getCurrent(CurrentUser cu) {
        return companies.findById(cu.companyId()).orElseThrow(() -> new NotFoundException("Empresa no encontrada"));
    }

    @Transactional
    public Company update(CurrentUser cu, UpdateCompanyRequest req) {
        Company c = getCurrent(cu);
        c.setName(req.name());
        c.setLegalName(blankToNull(req.legalName()));
        String previousZone = c.getTimeZone();
        if (!previousZone.equals(req.timeZone())) keepLocalTimes(c.getId(), previousZone, req.timeZone());
        c.setTimeZone(req.timeZone());
        c.setContactEmail(blankToNull(req.contactEmail()));
        c.setPhone(blankToNull(req.phone()));
        c.setAddress(blankToNull(req.address()));
        audit.record(cu.companyId(), cu.userId(), "COMPANY_UPDATED", "Company", c.getId(),
                Map.of("name", c.getName(), "timeZone", c.getTimeZone(), "previousTimeZone", previousZone));
        return c;
    }

    /**
     * Un turno «de 9 a 17» sigue siendo de 9 a 17 en la zona nueva: se corre el instante guardado de turnos, horas
     * extras y horas cargadas a mano o importadas. Los fichajes no: marcan el momento real.
     */
    private void keepLocalTimes(Long companyId, String from, String to) {
        String shift = "(%1$s at time zone ?) at time zone ?";
        db.update("update shifts set starts_at = " + shift.formatted("starts_at") + ", ends_at = " + shift.formatted("ends_at")
                        + ", break_starts_at = " + shift.formatted("break_starts_at") + ", break_ends_at = " + shift.formatted("break_ends_at")
                        + ", version = version + 1 where company_id = ? and starts_at is not null",
                from, to, from, to, from, to, from, to, companyId);
        for (String table : List.of("overtime_entries", "work_records")) {
            db.update("update " + table + " set starts_at = " + shift.formatted("starts_at") + ", ends_at = " + shift.formatted("ends_at")
                            + " where company_id = ?" + (table.equals("work_records") ? " and source <> 'CLOCK'" : ""),
                    from, to, from, to, companyId);
        }
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
