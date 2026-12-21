package com.shiftmanager.scheduling;

import com.shiftmanager.common.security.CurrentUserProvider;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

/** Feriados nacionales para resaltar en los calendarios (cualquier rol). */
@RestController
@RequestMapping("/api/holidays")
public class HolidayController {
    private final HolidayService service;
    private final CurrentUserProvider currentUser;

    public HolidayController(HolidayService service, CurrentUserProvider currentUser) {
        this.service = service;
        this.currentUser = currentUser;
    }

    @GetMapping
    public List<HolidayService.Holiday> list(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                             @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        currentUser.get(); // solo con una membresía vigente
        return service.between(from, to);
    }
}
