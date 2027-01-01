package com.shiftmanager.employee;

import com.shiftmanager.common.security.CurrentUser;

/** Un empleado pasó a ser encargado: deja de tener horario (se procesa en la misma transacción). */
public record EmployeePromoted(CurrentUser by, Long membershipId) {}
