package com.shiftmanager.dashboard;

import com.shiftmanager.common.security.CurrentUserProvider;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/** Inicio del dueño y el encargado: resumen de la semana o el mes en curso, de todas las sucursales o de una. */
@RestController
@RequestMapping("/api/dashboard")
public class DashboardController {
    private final DashboardService service;
    private final CurrentUserProvider currentUser;

    public DashboardController(DashboardService service, CurrentUserProvider currentUser) {
        this.service = service;
        this.currentUser = currentUser;
    }

    @GetMapping
    @PreAuthorize("hasRole('MANAGER')")
    public DashboardService.Dashboard get(@RequestParam(defaultValue = "WEEK") DashboardService.Period period,
                                          @RequestParam(required = false) Long branchId) {
        return service.get(currentUser.get(), period, branchId);
    }
}
