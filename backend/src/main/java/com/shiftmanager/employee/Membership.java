package com.shiftmanager.employee;

import java.time.Instant;
import com.shiftmanager.auth.User;
import com.shiftmanager.common.AuditedEntity;
import com.shiftmanager.company.Company;
import jakarta.persistence.*;

@Entity
@Table(name = "memberships")
public class Membership extends AuditedEntity {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "company_id")
    private Company company;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id")
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Role role;

    @Column(nullable = false)
    private boolean active = true;

    /** Cuándo la persona aceptó sumarse a esta empresa. NULL = invitada: todavía no puede entrar. */
    @Column(name = "accepted_at")
    private Instant acceptedAt;

    /** Pidió que se borren sus datos en esta empresa. */
    @Column(name = "erasure_requested_at")
    private Instant erasureRequestedAt;

    /** Sus datos personales ya se borraron (PersonalDataService): no se reactiva ni se edita. */
    @Column(name = "erased_at")
    private Instant erasedAt;

    protected Membership() {}

    public Membership(Company company, User user, Role role) {
        this.company = company;
        this.user = user;
        this.role = role;
    }

    public Long getId() { return id; }
    public Company getCompany() { return company; }
    public User getUser() { return user; }
    public Role getRole() { return role; }
    /** Solo mientras es una invitación sin aceptar: se había cargado con el correo de otra persona. */
    public void reassign(User user) {
        if (isAccepted()) throw new IllegalStateException("La invitación ya fue aceptada");
        this.user = user;
    }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
    public boolean isAccepted() { return acceptedAt != null; }
    public void accept(Instant now) { if (acceptedAt == null) acceptedAt = now; }
    public Instant getErasureRequestedAt() { return erasureRequestedAt; }
    public void setErasureRequestedAt(Instant at) { this.erasureRequestedAt = at; }
    public boolean isErased() { return erasedAt != null; }
    public void markErased(Instant now) { erasedAt = now; }
    public void setRole(Role role) { this.role = role; }
}
