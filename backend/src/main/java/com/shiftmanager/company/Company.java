package com.shiftmanager.company;

import com.shiftmanager.common.AuditedEntity;
import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "companies")
public class Company extends AuditedEntity {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String name;

    @Column(name = "legal_name")
    private String legalName;

    @Column(name = "time_zone", nullable = false)
    private String timeZone;

    @Column(name = "contact_email")
    private String contactEmail;

    private String phone;
    private String address;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private String settings = "{}";

    @Column(nullable = false)
    private boolean active = true;

    /** Código del link para sumarse (se crea la primera vez que el encargado lo pide). */
    @Column(name = "join_code")
    private String joinCode;

    @Column(name = "join_enabled", nullable = false)
    private boolean joinEnabled = true;

    protected Company() {}

    public Company(String name, String timeZone) {
        this.name = name.trim();
        this.timeZone = timeZone;
    }

    public Long getId() { return id; }
    public String getJoinCode() { return joinCode; }
    public void setJoinCode(String joinCode) { this.joinCode = joinCode; }
    public boolean isJoinEnabled() { return joinEnabled; }
    public void setJoinEnabled(boolean joinEnabled) { this.joinEnabled = joinEnabled; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name.trim(); }
    public String getLegalName() { return legalName; }
    public void setLegalName(String legalName) { this.legalName = legalName; }
    public String getTimeZone() { return timeZone; }
    public void setTimeZone(String timeZone) { this.timeZone = timeZone; }
    public String getContactEmail() { return contactEmail; }
    public void setContactEmail(String contactEmail) { this.contactEmail = contactEmail; }
    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }
    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address; }
    public String getSettings() { return settings; }
    public boolean isActive() { return active; }
}
