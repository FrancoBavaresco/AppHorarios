package com.shiftmanager.statistics;

import com.shiftmanager.branch.Branch;
import com.shiftmanager.common.AuditedEntity;
import com.shiftmanager.common.time.LocalRange;
import com.shiftmanager.employee.Membership;
import com.shiftmanager.scheduling.Shift;
import jakarta.persistence.*;

import java.time.Instant;
import java.time.LocalDate;

/** Horas trabajadas registradas a mano por el encargado: ligadas a un turno publicado o sueltas (fuera de planificación). */
@Entity
@Table(name = "work_records")
public class WorkRecord extends AuditedEntity {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false, updatable = false)
    private Long companyId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "membership_id", updatable = false)
    private Membership membership;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "branch_id")
    private Branch branch;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "shift_id", updatable = false)
    private Shift shift;

    @Column(name = "work_date", nullable = false, updatable = false)
    private LocalDate workDate;

    @Column(name = "starts_at", nullable = false)
    private Instant startsAt;

    @Column(name = "ends_at", nullable = false)
    private Instant endsAt;

    @Column(nullable = false, updatable = false)
    private String source = "MANUAL";

    private String notes;

    @Column(name = "recorded_by", nullable = false, updatable = false)
    private Long recordedBy;

    @Column(name = "updated_by")
    private Long updatedBy;

    protected WorkRecord() {}

    public WorkRecord(Membership membership, Branch branch, Shift shift, LocalDate workDate, Instant startsAt, Instant endsAt,
                      String notes, Long recordedBy) {
        this.companyId = membership.getCompany().getId();
        this.membership = membership;
        this.branch = branch;
        this.shift = shift;
        this.workDate = workDate;
        this.startsAt = startsAt;
        this.endsAt = endsAt;
        this.notes = notes;
        this.recordedBy = recordedBy;
    }

    void update(Instant startsAt, Instant endsAt, String notes, Long actor) {
        this.startsAt = startsAt;
        this.endsAt = endsAt;
        this.notes = notes;
        this.updatedBy = actor;
    }

    public double hours() { return LocalRange.hours(startsAt, endsAt); }

    public Long getId() { return id; }
    public Long getCompanyId() { return companyId; }
    public Membership getMembership() { return membership; }
    public Branch getBranch() { return branch; }
    public Shift getShift() { return shift; }
    public LocalDate getWorkDate() { return workDate; }
    public Instant getStartsAt() { return startsAt; }
    public Instant getEndsAt() { return endsAt; }
    public String getNotes() { return notes; }
    public Long getRecordedBy() { return recordedBy; }
}
