package com.shiftmanager.employee;

import com.shiftmanager.common.security.CurrentUserProvider;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/memberships")
public class MembershipController {
    private final MembershipRepository memberships;
    private final CurrentUserProvider currentUser;

    public MembershipController(MembershipRepository memberships, CurrentUserProvider currentUser) {
        this.memberships = memberships;
        this.currentUser = currentUser;
    }

    public record MembershipResponse(Long id, Long userId, String email, String firstName, String lastName,
                                     Role role, boolean active) {
        static MembershipResponse from(Membership m) {
            var u = m.getUser();
            return new MembershipResponse(m.getId(), u.getId(), u.getEmail(), u.getFirstName(), u.getLastName(),
                    m.getRole(), m.isActive());
        }
    }

    @GetMapping
    @PreAuthorize("hasRole('MANAGER')")
    @Transactional(readOnly = true)
    public List<MembershipResponse> list() {
        return memberships.findByCompany(currentUser.get().companyId()).stream()
                .map(MembershipResponse::from).toList();
    }
}
