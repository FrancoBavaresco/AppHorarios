package com.shiftmanager.scheduling;

import com.shiftmanager.common.error.InvalidRequestException;
import com.shiftmanager.common.security.CurrentUserProvider;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.DateTimeException;
import java.time.YearMonth;

/** Página «Alertas» del encargado y el dueño: alertas de planificación del mes, por sucursal. */
@RestController
@RequestMapping("/api/alerts")
public class AlertsController {
    private final AlertsService service;
    private final CurrentUserProvider currentUser;

    public AlertsController(AlertsService service, CurrentUserProvider currentUser) {
        this.service = service;
        this.currentUser = currentUser;
    }

    @GetMapping
    @PreAuthorize("hasRole('MANAGER')")
    public AlertsService.MonthAlerts month(@RequestParam int year, @RequestParam int month) {
        YearMonth period;
        try {
            period = YearMonth.of(year, month);
        } catch (DateTimeException e) {
            throw new InvalidRequestException("Mes inválido.");
        }
        if (year < 2000 || year > 2100) throw new InvalidRequestException("Mes inválido.");
        return service.month(currentUser.get(), period);
    }
}
