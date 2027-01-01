package com.shiftmanager.overtime;

import com.shiftmanager.branch.Branch;
import com.shiftmanager.common.AuditedEntity;
import com.shiftmanager.employee.Membership;
import jakarta.persistence.*;

import java.time.Instant;
import java.time.LocalDate;

/** RF-07: horas extras pedidas por el empleado (PENDING → APPROVED/REJECTED/CANCELLED) o cargadas por el encargado. */
@Entity
@Table(name = "overtime_entries")
public class OvertimeEntry extends AuditedEntity {
    public enum Status { PENDING, APPROVED, REJECTED, CANCELLED }
    public enum Source { EMPLOYEE_REQUEST, MANAGER_ENTRY }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Dos respuestas a la vez: la segunda choca y recibe 409. */
    @Version
    @Column(nullable = false)
    private long version;

    @Column(name = "company_id", nullable = false, updatable = false)
    private Long companyId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "membership_id", updatable = false)
    private Membership membership;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "branch_id")
    private Branch branch;

    @Column(name = "work_date", nullable = false)
    private LocalDate workDate;

    @Column(name = "starts_at", nullable = false)
    private Instant startsAt;

    @Column(name = "ends_at", nullable = false)
    private Instant endsAt;

    private String reason;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status = Status.PENDING;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private Source source;

    @Column(name = "reviewed_by")
    private Long reviewedBy;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    @Column(name = "review_comment")
    private String reviewComment;

    @Column(name = "created_by", nullable = false, updatable = false)
    private Long createdBy;

    protected OvertimeEntry() {}

    public OvertimeEntry(Membership membership, Branch branch, LocalDate workDate, Instant startsAt, Instant endsAt,
                         String reason, Source source, Long createdBy) {
        this.companyId = membership.getCompany().getId();
        this.membership = membership;
        this.branch = branch;
        this.workDate = workDate;
        this.startsAt = startsAt;
        this.endsAt = endsAt;
        this.reason = reason;
        this.source = source;
        this.createdBy = createdBy;
    }

    void review(Status result, Long reviewer, String comment, Instant now) {
        this.status = result;
        this.reviewedBy = reviewer;
        this.reviewedAt = now;
        this.reviewComment = comment;
    }

    void cancel() { status = Status.CANCELLED; }

    public double hours() { return com.shiftmanager.common.time.LocalRange.hours(startsAt, endsAt); }

    public Long getId() { return id; }
    public Long getCompanyId() { return companyId; }
    public Membership getMembership() { return membership; }
    public Branch getBranch() { return branch; }
    public LocalDate getWorkDate() { return workDate; }
    public Instant getStartsAt() { return startsAt; }
    public Instant getEndsAt() { return endsAt; }
    public String getReason() { return reason; }
    public Status getStatus() { return status; }
    public Source getSource() { return source; }
    public Long getReviewedBy() { return reviewedBy; }
    public Instant getReviewedAt() { return reviewedAt; }
    public String getReviewComment() { return reviewComment; }
    public Long getCreatedBy() { return createdBy; }
}
