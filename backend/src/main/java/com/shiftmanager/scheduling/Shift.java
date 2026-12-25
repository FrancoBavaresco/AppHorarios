package com.shiftmanager.scheduling;

import com.shiftmanager.common.AuditedEntity;
import com.shiftmanager.employee.Membership;
import jakarta.persistence.*;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;

/**
 * Turno asignado a un empleado (o vacante). work_date es el día de planificación; starts_at/ends_at son instantes
 * absolutos, por lo que un turno puede terminar al día siguiente. Los francos no tienen horario.
 * Horario cortado: dos tramos guardados como un turno con pausa (salida 1 = breakStartsAt, entrada 2 = breakEndsAt).
 */
@Entity
@Table(name = "shifts")
public class Shift extends AuditedEntity {
    public enum Status { ACTIVE, MODIFIED, SWAPPED, CANCELLED }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false, updatable = false)
    private Long companyId;

    @Column(name = "schedule_id", nullable = false, updatable = false)
    private Long scheduleId;

    /** NULL = turno vacante (sin empleado asignado). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "membership_id")
    private Membership membership;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "shift_type_id")
    private ShiftType shiftType;

    @Column(name = "work_date", nullable = false)
    private LocalDate workDate;

    @Column(name = "starts_at")
    private Instant startsAt;

    @Column(name = "ends_at")
    private Instant endsAt;

    @Column(name = "break_starts_at")
    private Instant breakStartsAt;

    @Column(name = "break_ends_at")
    private Instant breakEndsAt;

    @Column(name = "is_day_off", nullable = false)
    private boolean dayOff;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status = Status.ACTIVE;

    private String notes;

    @Version
    @Column(nullable = false)
    private int version;

    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    @Column(name = "updated_by")
    private Long updatedBy;

    /** Cuándo se avisó a la persona que el turno se acerca; se reinicia si el turno cambia. */
    @Column(name = "reminder_sent_at")
    private Instant reminderSentAt;

    /** Último cambio después de publicar (modificación o intercambio); null = como se publicó. */
    @Column(name = "modified_at")
    private Instant modifiedAt;

    protected Shift() {}

    public Shift(Schedule schedule, Membership membership, Long createdBy) {
        this.companyId = schedule.getCompanyId();
        this.scheduleId = schedule.getId();
        this.membership = membership;
        this.createdBy = createdBy;
        this.updatedBy = createdBy;
    }

    public void assign(Membership membership, ShiftType type, LocalDate workDate, Instant startsAt, Instant endsAt,
                       boolean dayOff, String notes, Long actor) {
        assign(membership, type, workDate, startsAt, endsAt, null, null, dayOff, notes, actor);
    }

    public void assign(Membership membership, ShiftType type, LocalDate workDate, Instant startsAt, Instant endsAt,
                       Instant breakStartsAt, Instant breakEndsAt, boolean dayOff, String notes, Long actor) {
        this.breakStartsAt = dayOff ? null : breakStartsAt;
        this.breakEndsAt = dayOff ? null : breakEndsAt;
        this.membership = membership;
        this.shiftType = type;
        this.workDate = workDate;
        this.dayOff = dayOff;
        this.startsAt = dayOff ? null : startsAt;
        this.endsAt = dayOff ? null : endsAt;
        this.notes = notes;
        this.updatedBy = actor;
        this.reminderSentAt = null;
    }

    public void markReminded(Instant at) { this.reminderSentAt = at; }
    public Instant getReminderSentAt() { return reminderSentAt; }

    /** Intercambio aprobado (RF-06): cada turno pasa a la otra persona. */
    public void swapWith(Shift other, Long actor) {
        Membership mine = this.membership;
        this.membership = other.membership;
        other.membership = mine;
        this.status = Status.SWAPPED;
        other.status = Status.SWAPPED;
        // La observación la escribió el encargado para quien tenía el turno: no viaja a la otra persona (queda en el historial)
        this.notes = other.notes = null;
        this.updatedBy = actor;
        other.updatedBy = actor;
        this.reminderSentAt = null;
        other.reminderSentAt = null;
        this.modifiedAt = other.modifiedAt = Instant.now();
    }

    public void markModified() {
        if (status == Status.ACTIVE) status = Status.MODIFIED;
        modifiedAt = Instant.now();
    }
    public Instant getModifiedAt() { return modifiedAt; }
    public void cancel(Long actor) { status = Status.CANCELLED; updatedBy = actor; }

    public boolean isVacant() { return membership == null; }

    /** Horas de trabajo: en un horario cortado no cuenta la pausa. */
    public Duration duration() {
        if (dayOff) return Duration.ZERO;
        Duration d = Duration.between(startsAt, endsAt);
        return isSplit() ? d.minus(Duration.between(breakStartsAt, breakEndsAt)) : d;
    }

    public boolean isSplit() { return breakStartsAt != null; }

    /** Inicio del tramo (1 o 2); un turno no cortado tiene un solo tramo. */
    public Instant segmentStart(int segment) { return segment == 2 ? breakEndsAt : startsAt; }

    /** Fin del tramo (1 o 2). */
    public Instant segmentEnd(int segment) { return segment == 2 ? endsAt : isSplit() ? breakStartsAt : endsAt; }

    public int segments() { return dayOff ? 0 : isSplit() ? 2 : 1; }

    /** «06:00–14:00» o, cortado, «09:00–13:00 / 17:00–21:00». */
    public String timeLabel(java.time.ZoneId zone) {
        if (dayOff) return "Franco";
        java.util.function.Function<Instant, String> hm = i -> i.atZone(zone).toLocalTime().toString();
        return isSplit()
                ? hm.apply(startsAt) + "–" + hm.apply(breakStartsAt) + " / " + hm.apply(breakEndsAt) + "–" + hm.apply(endsAt)
                : hm.apply(startsAt) + "–" + hm.apply(endsAt);
    }

    public Long getId() { return id; }
    public Long getCompanyId() { return companyId; }
    public Long getScheduleId() { return scheduleId; }
    public Membership getMembership() { return membership; }
    public ShiftType getShiftType() { return shiftType; }
    public LocalDate getWorkDate() { return workDate; }
    public Instant getStartsAt() { return startsAt; }
    public Instant getEndsAt() { return endsAt; }
    public Instant getBreakStartsAt() { return breakStartsAt; }
    public Instant getBreakEndsAt() { return breakEndsAt; }
    public boolean isDayOff() { return dayOff; }
    public Status getStatus() { return status; }
    public String getNotes() { return notes; }
    public int getVersion() { return version; }
}
