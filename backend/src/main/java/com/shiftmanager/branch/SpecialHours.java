package com.shiftmanager.branch;

import com.shiftmanager.branch.OpeningPlan.Hours;
import com.shiftmanager.branch.OpeningPlan.Season;
import com.shiftmanager.common.AuditedEntity;
import jakarta.persistence.*;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.util.List;

/** Temporada o días festivos de la empresa con su horario de apertura; rige en las sucursales elegidas o en todas. */
@Entity
@Table(name = "special_hours")
public class SpecialHours extends AuditedEntity {
    /** SEASON: un período. HOLIDAY: uno o más días sueltos. CLOSED: días o períodos en que no se abre. */
    public enum Kind { SEASON, HOLIDAY, CLOSED }

    /** MM-dd, inclusive; en un festivo from = to. */
    public record Dates(@NotNull @Pattern(regexp = OpeningPlan.MONTH_DAY) String from,
                        @NotNull @Pattern(regexp = OpeningPlan.MONTH_DAY) String to) {}

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false, updatable = false)
    private Long companyId;

    @Column(nullable = false)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Kind kind;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private List<Dates> dates;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private List<Hours> week;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "branch_ids", columnDefinition = "jsonb")
    private List<Long> branchIds;

    /** Solo ese año; null = todos los años. */
    private Integer year;

    protected SpecialHours() {}

    public SpecialHours(Long companyId) { this.companyId = companyId; }

    public void update(String name, Kind kind, List<Dates> dates, List<Hours> week, List<Long> branchIds, Integer year) {
        this.year = year;
        this.name = name.trim();
        this.kind = kind;
        this.dates = dates;
        this.week = week;
        this.branchIds = branchIds;
    }

    public boolean appliesTo(Long branchId) { return branchIds == null || branchIds.contains(branchId); }

    public List<Season> seasons() {
        return dates.stream().map(d -> new Season(name, d.from(), d.to(), week, year)).toList();
    }

    /** Las que rigen en una sucursal, listas para guardar en ella. */
    static List<Season> seasonsOf(List<SpecialHours> all, Long branchId) {
        return all.stream().filter(x -> x.appliesTo(branchId)).flatMap(x -> x.seasons().stream()).toList();
    }

    public Long getId() { return id; }
    public String getName() { return name; }
    public Kind getKind() { return kind; }
    public Integer getYear() { return year; }
    public List<Dates> getDates() { return dates; }
    public List<Hours> getWeek() { return week; }
    public List<Long> getBranchIds() { return branchIds; }
}
