package com.shiftmanager.scheduling;

import com.shiftmanager.common.security.CurrentUserProvider;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;

/** RF-05: calendario propio y de compañeros (mensual o semanal, filtrable por sucursal y persona). */
@RestController
@RequestMapping("/api/calendar")
public class CalendarController {
    private final CalendarService service;
    private final CurrentUserProvider currentUser;

    public CalendarController(CalendarService service, CurrentUserProvider currentUser) {
        this.service = service;
        this.currentUser = currentUser;
    }

    /** Para los avisos de «Mi horario» e Inicio: próximo y último día con turno propio publicado. */
    @GetMapping("/mine/around")
    public CalendarService.MyShiftDates around(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return service.around(currentUser.get(), date);
    }

    @GetMapping
    public CalendarService.CalendarView view(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                             @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                             @RequestParam(required = false) Long branchId,
                                             @RequestParam(required = false) Long membershipId,
                                             @RequestParam(defaultValue = "false") boolean mine,
                                             @RequestParam(defaultValue = "false") boolean ownBranch) {
        return service.view(currentUser.get(), from, to, branchId, membershipId, mine, ownBranch);
    }
}
