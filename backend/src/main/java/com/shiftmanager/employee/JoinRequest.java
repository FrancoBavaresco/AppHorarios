package com.shiftmanager.employee;

import com.shiftmanager.auth.User;
import com.shiftmanager.common.AuditedEntity;
import com.shiftmanager.company.Company;
import jakarta.persistence.*;

import java.time.Instant;

/** Pedido de una persona para sumarse a la empresa con el link de unión; el encargado lo aprueba o rechaza. */
@Entity
@Table(name = "join_requests")
public class JoinRequest extends AuditedEntity {
    public enum Status { PENDING, APPROVED, REJECTED }
    public enum Via { GOOGLE, PASSWORD }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Dos respuestas a la vez: la segunda choca y recibe 409. */
    @Version
    @Column(nullable = false)
    private long version;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "company_id", updatable = false)
    private Company company;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", updatable = false)
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status = Status.PENDING;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private Via via;

    @Column(name = "reviewed_by")
    private Long reviewedBy;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    protected JoinRequest() {}

    public JoinRequest(Company company, User user, Via via) {
        this.company = company;
        this.user = user;
        this.via = via;
    }

    void review(boolean approved, Long actor, Instant at) {
        this.status = approved ? Status.APPROVED : Status.REJECTED;
        this.reviewedBy = actor;
        this.reviewedAt = at;
    }

    public Long getId() { return id; }
    public Company getCompany() { return company; }
    public User getUser() { return user; }
    public Status getStatus() { return status; }
    public Via getVia() { return via; }
}
