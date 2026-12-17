package com.shiftmanager.company;

import com.shiftmanager.audit.AuditService;
import com.shiftmanager.common.error.NotFoundException;
import com.shiftmanager.common.security.CurrentUser;
import com.shiftmanager.company.CompanyDtos.UpdateCompanyRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

@Service
public class CompanyService {
    private final CompanyRepository companies;
    private final AuditService audit;

    public CompanyService(CompanyRepository companies, AuditService audit) {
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
        c.setTimeZone(req.timeZone());
        c.setContactEmail(blankToNull(req.contactEmail()));
        c.setPhone(blankToNull(req.phone()));
        c.setAddress(blankToNull(req.address()));
        audit.record(cu.companyId(), cu.userId(), "COMPANY_UPDATED", "Company", c.getId(),
                Map.of("name", c.getName(), "timeZone", c.getTimeZone()));
        return c;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
