package com.shiftmanager.branch;

import com.shiftmanager.common.AuditedEntity;
import jakarta.persistence.*;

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
}
