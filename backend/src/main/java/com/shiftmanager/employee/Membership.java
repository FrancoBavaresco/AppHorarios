package com.shiftmanager.employee;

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
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
    public void setRole(Role role) { this.role = role; }
}
