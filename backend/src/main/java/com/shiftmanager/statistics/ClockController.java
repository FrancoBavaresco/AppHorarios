package com.shiftmanager.statistics;

import com.shiftmanager.common.security.CurrentUserProvider;
import com.shiftmanager.statistics.WorkRecordDtos.ClockStatus;
import com.shiftmanager.statistics.WorkRecordDtos.WorkRecordResponse;
import org.springframework.web.bind.annotation.*;

/** Fichaje de la persona autenticada (encargados incluidos): estado, entrada y salida. */
@RestController
@RequestMapping("/api/clock")
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty("app.clock.enabled") // en pausa: sin esto no existe
public class ClockController {
    private final ClockService service;
    private final CurrentUserProvider currentUser;

    public ClockController(ClockService service, CurrentUserProvider currentUser) {
        this.service = service;
        this.currentUser = currentUser;
    }

    @GetMapping
    public ClockStatus status() {
        return service.status(currentUser.get());
    }

    @PostMapping("/in")
    public WorkRecordResponse clockIn() {
        return service.clockIn(currentUser.get());
    }

    @PostMapping("/out")
    public WorkRecordResponse clockOut() {
        return service.clockOut(currentUser.get());
    }
}
