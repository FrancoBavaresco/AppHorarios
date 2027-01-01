package com.shiftmanager.absence;

import com.shiftmanager.branch.Branch;
import com.shiftmanager.common.AuditedEntity;
import com.shiftmanager.employee.Membership;
import jakarta.persistence.*;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/** Falta o licencia de una persona, por días corridos (REPORTED → CONFIRMED/REJECTED; se anula con CANCELLED). */
@Entity
@Table(name = "absences")
public class Absence extends AuditedEntity {
    /** NO_SHOW (faltó sin avisar) solo lo registra el encargado. */
    public enum Kind { SICK, FAMILY, STUDY, PERSONAL, LEAVE, NO_SHOW }

    public enum Status { REPORTED, CONFIRMED, REJECTED, CANCELLED }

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

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Kind kind;

    @Column(name = "starts_on", nullable = false)
    private LocalDate startsOn;

    @Column(name = "ends_on", nullable = false)
    private LocalDate endsOn;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    private String note;

    @Column(name = "review_comment")
    private String reviewComment;

    @Column(name = "created_by", nullable = false, updatable = false)
    private Long createdBy;

    @Column(name = "reviewed_by")
    private Long reviewedBy;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    protected Absence() {}

    public Absence(Membership membership, Branch branch, Kind kind, LocalDate startsOn, LocalDate endsOn, String note, Status status, Long createdBy) {
        this.companyId = membership.getCompany().getId();
        this.membership = membership;
        this.status = status;
        this.createdBy = createdBy;
        update(branch, kind, startsOn, endsOn, note);
    }

    public void update(Branch branch, Kind kind, LocalDate startsOn, LocalDate endsOn, String note) {
        this.branch = branch;
        this.kind = kind;
        this.startsOn = startsOn;
        this.endsOn = endsOn;
        this.note = note;
    }

    public void review(boolean confirm, Long by, String comment) {
        status = confirm ? Status.CONFIRMED : Status.REJECTED;
        reviewedBy = by;
        reviewComment = comment;
        reviewedAt = Instant.now();
    }

    public void cancel(Long by) {
        status = Status.CANCELLED;
        reviewedBy = by;
        reviewedAt = Instant.now();
    }

    /** La persona dejó la empresa a mitad de la licencia. */
    public void endOn(LocalDate lastDay) { endsOn = lastDay; }

    /** Días corridos, contando el primero y el último. */
    public long days() { return ChronoUnit.DAYS.between(startsOn, endsOn) + 1; }

    public boolean isOpen() { return status == Status.REPORTED || status == Status.CONFIRMED; }
    public boolean covers(LocalDate d) { return !d.isBefore(startsOn) && !d.isAfter(endsOn); }

    public Long getId() { return id; }
    public Long getCompanyId() { return companyId; }
    public Membership getMembership() { return membership; }
    public Branch getBranch() { return branch; }
    public Kind getKind() { return kind; }
    public LocalDate getStartsOn() { return startsOn; }
    public LocalDate getEndsOn() { return endsOn; }
    public Status getStatus() { return status; }
    public String getNote() { return note; }
    public String getReviewComment() { return reviewComment; }
    public Long getCreatedBy() { return createdBy; }
    public Long getReviewedBy() { return reviewedBy; }
}
