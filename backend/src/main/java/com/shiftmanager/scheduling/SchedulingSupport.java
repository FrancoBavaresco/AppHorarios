package com.shiftmanager.scheduling;

import com.shiftmanager.common.error.NotFoundException;
import com.shiftmanager.common.security.CurrentUser;
import com.shiftmanager.company.CompanyRepository;
import org.springframework.stereotype.Component;

import java.time.Month;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.TextStyle;
import java.util.Locale;

/** Utilidades compartidas del módulo: búsqueda acotada a la empresa activa y zona horaria. */
@Component
public class SchedulingSupport {
    static final String AUDIT_ENTITY = "Schedule";
    private static final Locale ES = Locale.of("es");

    private final ScheduleRepository schedules;
    private final CompanyRepository companies;

    public SchedulingSupport(ScheduleRepository schedules, CompanyRepository companies) {
        this.schedules = schedules;
        this.companies = companies;
    }

    Schedule schedule(CurrentUser cu, Long id) {
        return schedules.findByIdAndCompanyId(id, cu.companyId())
                .orElseThrow(() -> new NotFoundException("Calendario no encontrado"));
    }

    public ZoneId zone(Long companyId) {
        return ZoneId.of(companies.findById(companyId).orElseThrow().getTimeZone());
    }

    static String monthLabel(YearMonth p) {
        String m = p.getMonth().getDisplayName(TextStyle.FULL, ES);
        return Character.toUpperCase(m.charAt(0)) + m.substring(1) + " " + p.getYear();
    }

    static String monthLabel(Month month, int year) {
        return monthLabel(YearMonth.of(year, month));
    }
}
