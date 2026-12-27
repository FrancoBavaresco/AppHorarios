package com.shiftmanager.employee;

import com.shiftmanager.common.AuditedEntity;
import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Información laboral del empleado dentro de una empresa (1:1 con la membresía). */
@Entity
@Table(name = "employee_profiles")
public class EmployeeProfile extends AuditedEntity {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "membership_id")
    private Membership membership;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(name = "employee_code")
    private String employeeCode;

    private String position;
    private String phone;

    @Column(name = "hire_date")
    private LocalDate hireDate;

    @Column(name = "weekly_hours")
    private BigDecimal weeklyHours;

    private String notes;

    @Column(name = "is_floater", nullable = false)
    private boolean floater;

    @Enumerated(EnumType.STRING)
    @Column(name = "staff_type", nullable = false)
    private StaffType staffType = StaffType.REGULAR;

    protected EmployeeProfile() {}

    public EmployeeProfile(Membership membership) {
        this.membership = membership;
        this.companyId = membership.getCompany().getId();
    }

    public Long getId() { return id; }
    public Membership getMembership() { return membership; }
    public Long getCompanyId() { return companyId; }
    public String getEmployeeCode() { return employeeCode; }
    public String getPosition() { return position; }
    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }
    public LocalDate getHireDate() { return hireDate; }
    public BigDecimal getWeeklyHours() { return weeklyHours; }
    public String getNotes() { return notes; }
    /** Franquero: cubre francos en distintas sucursales. */
    public boolean isFloater() { return floater; }
    public StaffType getStaffType() { return staffType; }

    public void update(String employeeCode, String position, String phone, LocalDate hireDate,
                       BigDecimal weeklyHours, String notes, StaffType staffType) {
        this.employeeCode = employeeCode;
        this.position = position;
        this.phone = phone;
        this.hireDate = hireDate;
        this.weeklyHours = weeklyHours;
        this.notes = notes;
        this.staffType = staffType == null ? StaffType.REGULAR : staffType;
        this.floater = this.staffType == StaffType.FLOATER;
    }
}
