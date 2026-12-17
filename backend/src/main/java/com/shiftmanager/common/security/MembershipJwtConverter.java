package com.shiftmanager.common.security;

import com.shiftmanager.employee.MembershipRepository;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Convierte un JWT válido en {@link CurrentUser}, revalidando en cada request que el usuario
 * y su membresía en la empresa del token sigan activos. El rol se toma de la base de datos.
 */
@Component
public class MembershipJwtConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    private final MembershipRepository memberships;

    public MembershipJwtConverter(MembershipRepository memberships) {
        this.memberships = memberships;
    }

    @Override
    @Transactional(readOnly = true)
    public AbstractAuthenticationToken convert(Jwt jwt) {
        Long userId = Long.valueOf(jwt.getSubject());
        Object cid = jwt.getClaim(JwtService.CLAIM_COMPANY);
        if (cid == null) throw new DisabledException("Token sin empresa activa");
        Long companyId = ((Number) cid).longValue();

        var m = memberships.findActive(userId, companyId)
                .orElseThrow(() -> new DisabledException("Membresía inactiva o inexistente"));
        var user = m.getUser();
        return new CurrentUserAuthentication(
                new CurrentUser(user.getId(), user.getEmail(), companyId, m.getId(), m.getRole()), jwt);
    }
}
