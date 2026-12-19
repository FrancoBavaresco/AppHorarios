package com.shiftmanager.common.security;

import com.shiftmanager.employee.Role;

/**
 * Identidad autenticada del request. companyId y role se resuelven desde la base de datos
 * (membresía activa), nunca desde datos enviados por el cliente.
 */
public record CurrentUser(Long userId, String email, Long companyId, Long membershipId, Role role) {
    /** Dueño o encargado (el dueño tiene todas las funciones del encargado). */
    public boolean isManager() { return role.manages(); }
    public boolean isOwner() { return role == Role.OWNER; }
}
