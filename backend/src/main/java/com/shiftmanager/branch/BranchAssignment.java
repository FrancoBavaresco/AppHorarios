package com.shiftmanager.branch;

import com.shiftmanager.employee.Membership;
import jakarta.persistence.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;
import java.time.LocalDate;

/** Período en que un empleado tiene una sucursal como base. end_date NULL = vigente. */
@Entity
@Table(name = "branch_assignments")
public class BranchAssignment {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false, updatable = false)
    private Long companyId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "membership_id", updatable = false)
    private Membership membership;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "branch_id", updatable = false)
    private Branch branch;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "end_date")
    private LocalDate endDate;

    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected BranchAssignment() {}

    public BranchAssignment(Membership membership, Branch branch, LocalDate startDate, Long createdBy) {
        this.companyId = branch.getCompanyId();
        this.membership = membership;
        this.branch = branch;
        this.startDate = startDate;
        this.createdBy = createdBy;
    }

    public boolean covers(LocalDate from, LocalDate to) {
        return !startDate.isAfter(to) && (endDate == null || !endDate.isBefore(from));
    }

    /** Vuelve a ser la vigente (se canceló el traslado que la cerraba). */
    public void reopen() { this.endDate = null; }

    public void close(LocalDate endDate) { this.endDate = endDate; }

    public Long getId() { return id; }
    public Membership getMembership() { return membership; }
    public Branch getBranch() { return branch; }
    public LocalDate getStartDate() { return startDate; }
    public LocalDate getEndDate() { return endDate; }
    public Instant getCreatedAt() { return createdAt; }
}
