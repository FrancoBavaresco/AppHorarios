package com.shiftmanager.absence;

import com.shiftmanager.common.security.CurrentUser;

import java.time.LocalDate;

/** El encargado decidió dejar vacantes los turnos de alguien que no va a estar (misma transacción). */
public record AbsenceShiftsFreed(CurrentUser by, Long membershipId, LocalDate from, LocalDate to) {}
