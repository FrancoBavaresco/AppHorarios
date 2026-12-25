package com.shiftmanager.employee;

import com.shiftmanager.common.security.CurrentUser;

/** Una persona fue dada de baja: cada módulo libera lo que tenía a futuro, en la misma transacción. */
public record EmployeeDeactivated(CurrentUser by, Long membershipId) {}
