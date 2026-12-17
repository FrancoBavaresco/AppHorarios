package com.shiftmanager.scheduling;

import com.shiftmanager.common.AuditedEntity;
import jakarta.persistence.*;

import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;

/** Calendario mensual de una empresa. DRAFT hasta la primera publicación. */
@Entity
@Table(name = "schedules")
public class Schedule extends AuditedEntity {
    public enum Status { DRAFT, PUBLISHED }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false, updatable = false)
    private Long companyId;

    @Column(nullable = false, updatable = false)
    private short year;

    @Column(nullable = false, updatable = false)
    private short month;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status = Status.DRAFT;

    @Column(name = "current_version", nullable = false)
    private int currentVersion;

    @Column(name = "published_at")
    private Instant publishedAt;

    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    protected Schedule() {}

    public Schedule(Long companyId, YearMonth period, Long createdBy) {
        this.companyId = companyId;
        this.year = (short) period.getYear();
        this.month = (short) period.getMonthValue();
        this.createdBy = createdBy;
    }

    public int publish(Instant now) {
        this.status = Status.PUBLISHED;
        this.publishedAt = now;
        return ++currentVersion;
    }

    public YearMonth period() { return YearMonth.of(year, month); }
    public boolean contains(LocalDate date) { return period().equals(YearMonth.from(date)); }
    public boolean isPublished() { return status == Status.PUBLISHED; }
    /** Nunca publicado: sus turnos se pueden borrar físicamente sin perder historial. */
    public boolean neverPublished() { return currentVersion == 0; }

    public Long getId() { return id; }
    public Long getCompanyId() { return companyId; }
    public Status getStatus() { return status; }
    public int getCurrentVersion() { return currentVersion; }
    public Instant getPublishedAt() { return publishedAt; }
}
