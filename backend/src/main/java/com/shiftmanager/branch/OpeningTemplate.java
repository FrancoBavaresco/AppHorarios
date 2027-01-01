package com.shiftmanager.branch;

import com.shiftmanager.common.AuditedEntity;
import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Horario de apertura predefinido de la empresa, para copiarlo a sus sucursales. */
@Entity
@Table(name = "opening_templates")
public class OpeningTemplate extends AuditedEntity {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false, updatable = false)
    private Long companyId;

    @Column(nullable = false)
    private String name;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private OpeningPlan plan;

    protected OpeningTemplate() {}

    public OpeningTemplate(Long companyId, String name, OpeningPlan plan) {
        this.companyId = companyId;
        update(name, plan);
    }

    public void update(String name, OpeningPlan plan) {
        this.name = name.trim();
        this.plan = plan;
    }

    public Long getId() { return id; }
    public String getName() { return name; }
    public OpeningPlan getPlan() { return plan; }
}
