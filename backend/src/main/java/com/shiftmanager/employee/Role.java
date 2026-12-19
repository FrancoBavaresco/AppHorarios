package com.shiftmanager.employee;

/**
 * OWNER: dueño de la empresa (todo lo del encargado y además da o quita el rol de encargado y administra sus cuentas).
 * MANAGER: encargado. EMPLOYEE: empleado.
 */
public enum Role {
    OWNER, MANAGER, EMPLOYEE;

    /** Dueño o encargado: tiene las funciones de administración. */
    public boolean manages() { return this != EMPLOYEE; }
}
