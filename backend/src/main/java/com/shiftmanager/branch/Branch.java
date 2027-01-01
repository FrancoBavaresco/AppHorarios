package com.shiftmanager.branch;

import com.shiftmanager.common.AuditedEntity;
import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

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

    /** Horarios anteriores, del más viejo al más nuevo. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "opening_history", nullable = false, columnDefinition = "jsonb")
    private List<OpeningPlan.Past> openingHistory = List.of();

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
    public List<OpeningPlan.Past> getOpeningHistory() { return openingHistory; }

    /** Horario que regía (o va a regir) ese día; null = sin definir. */
    public OpeningPlan openingOn(LocalDate date) {
        for (OpeningPlan.Past p : openingHistory) if (!LocalDate.parse(p.until()).isBefore(date)) return p.plan();
        return openingHours;
    }

    /** Cambia el horario desde hoy: los días pasados conservan el anterior (varios cambios el mismo día cuentan como uno). */
    public void changeOpeningHours(OpeningPlan next, LocalDate today) {
        String yesterday = today.minusDays(1).toString();
        if (openingHistory.isEmpty() || openingHistory.getLast().until().compareTo(yesterday) < 0) {
            List<OpeningPlan.Past> history = new ArrayList<>(openingHistory);
            history.add(new OpeningPlan.Past(yesterday, openingHours));
            openingHistory = history;
        }
        openingHours = next;
    }
    public int getMaxOnVacation() { return maxOnVacation; }
    public void setMaxOnVacation(int maxOnVacation) { this.maxOnVacation = maxOnVacation; }
}
