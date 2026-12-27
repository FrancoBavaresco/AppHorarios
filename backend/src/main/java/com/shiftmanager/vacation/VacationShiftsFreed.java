package com.shiftmanager.vacation;

import com.shiftmanager.common.security.CurrentUser;

import java.time.LocalDate;

/** El encargado decidió liberar los turnos de una persona en sus vacaciones aprobadas (misma transacción). */
public record VacationShiftsFreed(CurrentUser by, Long membershipId, LocalDate from, LocalDate to) {}
