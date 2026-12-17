package com.shiftmanager.common.security;

import com.shiftmanager.employee.Role;

/**
 * Identidad autenticada del request. companyId y role se resuelven desde la base de datos
 * (membresía activa), nunca desde datos enviados por el cliente.
 */
public record CurrentUser(Long userId, String email, Long companyId, Long membershipId, Role role) {
    public boolean isManager() { return role == Role.MANAGER; }
}
