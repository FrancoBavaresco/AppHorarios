package com.shiftmanager.absence;

import com.shiftmanager.common.security.CurrentUser;

import java.time.LocalDate;

/** Una ausencia confirmada cae en días de vacaciones aprobadas: esos días dejan de ser vacaciones (misma transacción). */
public record AbsenceOverVacation(CurrentUser by, Long membershipId, LocalDate from, LocalDate to) {}
