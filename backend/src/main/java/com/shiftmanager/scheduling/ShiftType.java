package com.shiftmanager.scheduling;

import jakarta.persistence.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;
import java.time.LocalTime;

@Entity
@Table(name = "shift_types")
public class ShiftType {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false, updatable = false)
    private Long companyId;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private String color;

    @Column(name = "default_start")
    private LocalTime defaultStart;

    @Column(name = "default_end")
    private LocalTime defaultEnd;

    /** Tipo cortado: pausa por defecto (salida del primer tramo y entrada del segundo). */
    @Column(name = "default_break_start")
    private LocalTime defaultBreakStart;

    @Column(name = "default_break_end")
    private LocalTime defaultBreakEnd;

    @Column(name = "is_day_off", nullable = false)
    private boolean dayOff;

    @Column(nullable = false)
    private boolean active = true;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected ShiftType() {}

    public ShiftType(Long companyId, String name, String color, LocalTime defaultStart, LocalTime defaultEnd, boolean dayOff) {
        this.companyId = companyId;
        update(name, color, defaultStart, defaultEnd, dayOff);
    }

    public ShiftType(Long companyId, String name, String color, LocalTime defaultStart, LocalTime defaultEnd,
                     LocalTime breakStart, LocalTime breakEnd) {
        this.companyId = companyId;
        update(name, color, defaultStart, defaultEnd, breakStart, breakEnd, false);
    }

    public void update(String name, String color, LocalTime defaultStart, LocalTime defaultEnd, LocalTime breakStart,
                       LocalTime breakEnd, boolean dayOff) {
        update(name, color, defaultStart, defaultEnd, dayOff);
        this.defaultBreakStart = dayOff || defaultStart == null ? null : breakStart;
        this.defaultBreakEnd = dayOff || defaultStart == null ? null : breakEnd;
    }

    public void update(String name, String color, LocalTime defaultStart, LocalTime defaultEnd, boolean dayOff) {
        this.defaultBreakStart = null;
        this.defaultBreakEnd = null;
        this.name = name.trim();
        this.color = color;
        this.dayOff = dayOff;
        this.defaultStart = dayOff ? null : defaultStart;
        this.defaultEnd = dayOff ? null : defaultEnd;
    }

    public Long getId() { return id; }
    public Long getCompanyId() { return companyId; }
    public String getName() { return name; }
    public String getColor() { return color; }
    public LocalTime getDefaultStart() { return defaultStart; }
    public LocalTime getDefaultEnd() { return defaultEnd; }
    public LocalTime getDefaultBreakStart() { return defaultBreakStart; }
    public LocalTime getDefaultBreakEnd() { return defaultBreakEnd; }
    public boolean isSplit() { return defaultBreakStart != null; }
    public boolean isDayOff() { return dayOff; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
}
