package com.shiftmanager.scheduling;

import jakarta.persistence.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;

/** Instantánea inmutable de un calendario en el momento de publicarlo. */
@Entity
@Table(name = "schedule_versions")
public class ScheduleVersion {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "schedule_id", nullable = false, updatable = false)
    private Long scheduleId;

    @Column(name = "company_id", nullable = false, updatable = false)
    private Long companyId;

    @Column(name = "version_number", nullable = false, updatable = false)
    private int versionNumber;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb", updatable = false)
    private String snapshot;

    @Column(name = "change_summary", updatable = false)
    private String changeSummary;

    @Column(name = "published_by", nullable = false, updatable = false)
    private Long publishedBy;

    @CreationTimestamp
    @Column(name = "published_at", nullable = false, updatable = false)
    private Instant publishedAt;

    protected ScheduleVersion() {}

    public ScheduleVersion(Schedule s, int versionNumber, String snapshot, String changeSummary, Long publishedBy) {
        this.scheduleId = s.getId();
        this.companyId = s.getCompanyId();
        this.versionNumber = versionNumber;
        this.snapshot = snapshot;
        this.changeSummary = changeSummary;
        this.publishedBy = publishedBy;
    }

    public Long getId() { return id; }
    public int getVersionNumber() { return versionNumber; }
    public String getSnapshot() { return snapshot; }
    public String getChangeSummary() { return changeSummary; }
    public Long getPublishedBy() { return publishedBy; }
    public Instant getPublishedAt() { return publishedAt; }
}
