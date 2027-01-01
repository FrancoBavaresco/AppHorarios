package com.shiftmanager.branch;

import com.shiftmanager.common.AuditedEntity;
import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Sucursal de una empresa: tiene su personal y sus calendarios. */
@Entity
@Table(name = "branches")
public class Branch extends AuditedEntity {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false, updatable = false)
    private Long companyId;

    @Column(nullable = false)
    private String name;

    private String address;

    @Column(nullable = false)
    private boolean active = true;

    /** Cuántas personas de esta sucursal pueden estar de vacaciones a la vez (módulo vacation). */
    @Column(name = "max_on_vacation", nullable = false)
    private int maxOnVacation = 1;

    /** Cuántas personas tienen que estar a la vez (alertas del calendario). 1 = no se avisa si hay una sola. */
    @Column(name = "min_staff", nullable = false)
    private int minStaff = 2;

    /** Horario de apertura y cierre; null = sin definir (los turnos no tienen límite). */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "opening_hours", columnDefinition = "jsonb")
    private OpeningPlan openingHours;

    protected Branch() {}

    public Branch(Long companyId, String name, String address) {
        this.companyId = companyId;
        update(name, address);
    }

    public void update(String name, String address) {
        this.name = name.trim();
        this.address = address == null || address.isBlank() ? null : address.trim();
    }

    public Long getId() { return id; }
    public Long getCompanyId() { return companyId; }
    public String getName() { return name; }
    public String getAddress() { return address; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
    public int getMinStaff() { return minStaff; }
    public void setMinStaff(int minStaff) { this.minStaff = minStaff; }
    public OpeningPlan getOpeningHours() { return openingHours; }
    public void setOpeningHours(OpeningPlan openingHours) { this.openingHours = openingHours; }
    public int getMaxOnVacation() { return maxOnVacation; }
    public void setMaxOnVacation(int maxOnVacation) { this.maxOnVacation = maxOnVacation; }
}
