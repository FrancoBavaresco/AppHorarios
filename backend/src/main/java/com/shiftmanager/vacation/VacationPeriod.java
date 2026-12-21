package com.shiftmanager.vacation;

import com.shiftmanager.branch.Branch;
import com.shiftmanager.common.AuditedEntity;
import jakarta.persistence.*;

import java.time.LocalDate;

/** Período en el que se pueden pedir vacaciones (de una sucursal o, sin sucursal, de todas). */
@Entity
@Table(name = "vacation_periods")
public class VacationPeriod extends AuditedEntity {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false, updatable = false)
    private Long companyId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "branch_id")
    private Branch branch;

    @Column(nullable = false)
    private String name;

    @Column(name = "starts_on", nullable = false)
    private LocalDate startsOn;

    @Column(name = "ends_on", nullable = false)
    private LocalDate endsOn;

    @Column(name = "min_days")
    private Integer minDays;

    @Column(name = "max_days")
    private Integer maxDays;

    @Column(nullable = false)
    private boolean active = true;

    protected VacationPeriod() {}

    public VacationPeriod(Long companyId) {
        this.companyId = companyId;
    }

    public void update(Branch branch, String name, LocalDate startsOn, LocalDate endsOn, Integer minDays, Integer maxDays) {
        this.branch = branch;
        this.name = name.trim();
        this.startsOn = startsOn;
        this.endsOn = endsOn;
        this.minDays = minDays;
        this.maxDays = maxDays;
    }

    /** ¿Se aplica a quien tiene esta sucursal como base? */
    public boolean appliesTo(Branch b) {
        return branch == null || (b != null && branch.getId().equals(b.getId()));
    }

    public boolean covers(LocalDate from, LocalDate to) {
        return !from.isBefore(startsOn) && !to.isAfter(endsOn);
    }

    public Long getId() { return id; }
    public Long getCompanyId() { return companyId; }
    public Branch getBranch() { return branch; }
    public String getName() { return name; }
    public LocalDate getStartsOn() { return startsOn; }
    public LocalDate getEndsOn() { return endsOn; }
    public Integer getMinDays() { return minDays; }
    public Integer getMaxDays() { return maxDays; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
}
