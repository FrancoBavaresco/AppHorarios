package com.shiftmanager.statistics;

import com.shiftmanager.branch.Branch;
import com.shiftmanager.common.AuditedEntity;
import com.shiftmanager.common.time.LocalRange;
import com.shiftmanager.employee.Membership;
import com.shiftmanager.scheduling.Shift;
import jakarta.persistence.*;

import java.time.Instant;
import java.time.LocalDate;

/**
 * Horas trabajadas: cargadas a mano por el encargado (MANUAL), importadas de un archivo de fichajes (IMPORT) o marcadas
 * por la persona al entrar y salir (CLOCK). Ligadas a un turno publicado o sueltas. Sin salida ⇒ fichaje abierto.
 */
@Entity
@Table(name = "work_records")
public class WorkRecord extends AuditedEntity {
    public enum Source { MANUAL, IMPORT, CLOCK }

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

    /** Tramo del turno al que corresponde (1, o 2 en el segundo tramo de un horario cortado). */
    @Column(nullable = false, updatable = false)
    private int segment = 1;

    @Column(name = "work_date", nullable = false, updatable = false)
    private LocalDate workDate;

    @Column(name = "starts_at", nullable = false)
    private Instant startsAt;

    @Column(name = "ends_at")
    private Instant endsAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private Source source = Source.MANUAL;

    private String notes;

    @Column(name = "recorded_by", nullable = false, updatable = false)
    private Long recordedBy;

    @Column(name = "updated_by")
    private Long updatedBy;

    protected WorkRecord() {}

    public WorkRecord(Membership membership, Branch branch, Shift shift, LocalDate workDate, Instant startsAt, Instant endsAt,
                      String notes, Long recordedBy) {
        this(membership, branch, shift, workDate, startsAt, endsAt, notes, recordedBy, Source.MANUAL);
    }

    public WorkRecord(Membership membership, Branch branch, Shift shift, LocalDate workDate, Instant startsAt, Instant endsAt,
                      String notes, Long recordedBy, Source source) {
        this.source = source;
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

    public WorkRecord(Membership membership, Branch branch, Shift shift, int segment, LocalDate workDate, Instant startsAt,
                      Instant endsAt, String notes, Long recordedBy, Source source) {
        this(membership, branch, shift, workDate, startsAt, endsAt, notes, recordedBy, source);
        this.segment = shift == null ? 1 : segment;
    }

    public int getSegment() { return segment; }

    void update(Instant startsAt, Instant endsAt, String notes, Long actor) {
        this.startsAt = startsAt;
        this.endsAt = endsAt;
        this.notes = notes;
        this.updatedBy = actor;
    }

    void close(Instant endsAt, Long actor) {
        this.endsAt = endsAt;
        this.updatedBy = actor;
    }

    public boolean isOpen() { return endsAt == null; }

    /** Un fichaje abierto todavía no suma horas. */
    public double hours() { return endsAt == null ? 0 : LocalRange.hours(startsAt, endsAt); }

    public Long getId() { return id; }
    public Long getCompanyId() { return companyId; }
    public Membership getMembership() { return membership; }
    public Branch getBranch() { return branch; }
    public Shift getShift() { return shift; }
    public LocalDate getWorkDate() { return workDate; }
    public Instant getStartsAt() { return startsAt; }
    public Instant getEndsAt() { return endsAt; }
    public String getNotes() { return notes; }
    public Source getSource() { return source; }
    public Long getRecordedBy() { return recordedBy; }
}
