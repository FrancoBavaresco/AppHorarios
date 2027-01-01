package com.shiftmanager.vacation;

import com.shiftmanager.branch.Branch;
import com.shiftmanager.common.AuditedEntity;
import com.shiftmanager.employee.Membership;
import jakarta.persistence.*;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/** Pedido de vacaciones (PENDING → APPROVED/REJECTED; el empleado lo cancela pendiente, el encargado también aprobado). */
@Entity
@Table(name = "vacation_requests")
public class VacationRequest extends AuditedEntity {
    public enum Status { PENDING, APPROVED, REJECTED, CANCELLED }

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

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "branch_id")
    private Branch branch;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "period_id")
    private VacationPeriod period;

    @Column(name = "starts_on", nullable = false)
    private LocalDate startsOn;

    @Column(name = "ends_on", nullable = false)
    private LocalDate endsOn;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status = Status.PENDING;

    private String note;

    @Column(name = "review_comment")
    private String reviewComment;

    @Column(name = "reviewed_by")
    private Long reviewedBy;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    protected VacationRequest() {}

    public VacationRequest(Membership membership, Branch branch, VacationPeriod period, LocalDate startsOn, LocalDate endsOn, String note) {
        this.companyId = membership.getCompany().getId();
        this.membership = membership;
        this.branch = branch;
        this.period = period;
        this.startsOn = startsOn;
        this.endsOn = endsOn;
        this.note = note;
    }

    /** Días corridos, contando el primero y el último. */
    public long days() {
        return ChronoUnit.DAYS.between(startsOn, endsOn) + 1;
    }

    public boolean isOpen() {
        return status == Status.PENDING || status == Status.APPROVED;
    }

    public void review(boolean approve, Long by, String comment) {
        status = approve ? Status.APPROVED : Status.REJECTED;
        reviewedBy = by;
        reviewComment = comment;
        reviewedAt = Instant.now();
    }

    /** La persona se fue a mitad de sus vacaciones: queda registrado lo que ya se tomó. */
    public void endOn(LocalDate lastDay) { endsOn = lastDay; }
    public void startOn(LocalDate firstDay) { startsOn = firstDay; }

    public void cancel(Long by) {
        status = Status.CANCELLED;
        reviewedBy = by;
        reviewedAt = Instant.now();
    }

    public Long getId() { return id; }
    public Long getCompanyId() { return companyId; }
    public Membership getMembership() { return membership; }
    public Branch getBranch() { return branch; }
    public VacationPeriod getPeriod() { return period; }
    public LocalDate getStartsOn() { return startsOn; }
    public LocalDate getEndsOn() { return endsOn; }
    public Status getStatus() { return status; }
    public String getNote() { return note; }
    public String getReviewComment() { return reviewComment; }
    public Long getReviewedBy() { return reviewedBy; }
    public Instant getReviewedAt() { return reviewedAt; }
}
