package com.shiftmanager.scheduling;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ShiftRepository extends JpaRepository<Shift, Long> {

    @Query("""
            select s from Shift s left join fetch s.membership m left join fetch m.user left join fetch s.shiftType
            where s.scheduleId = :scheduleId and s.status <> com.shiftmanager.scheduling.Shift.Status.CANCELLED
            order by s.workDate, s.startsAt, s.id
            """)
    List<Shift> findLiveBySchedule(Long scheduleId);

    /** Como findLiveBySchedule, para varios calendarios a la vez. */
    @Query("""
            select s from Shift s left join fetch s.membership m left join fetch m.user left join fetch s.shiftType
            where s.scheduleId in :scheduleIds and s.status <> com.shiftmanager.scheduling.Shift.Status.CANCELLED
            order by s.workDate, s.startsAt, s.id
            """)
    List<Shift> findLiveBySchedules(Collection<Long> scheduleIds);

    /** Turnos de esas personas en el rango, en cualquier sucursal: reglas que miran a la persona. */
    @Query("""
            select s from Shift s join fetch s.membership m join fetch m.user left join fetch s.shiftType
            where s.companyId = :companyId and m.id in :membershipIds and s.workDate between :from and :to
              and s.status <> com.shiftmanager.scheduling.Shift.Status.CANCELLED
            order by s.workDate, s.startsAt, s.id
            """)
    List<Shift> findLiveForMembers(Long companyId, Collection<Long> membershipIds, LocalDate from, LocalDate to);

    /** Turnos vigentes de una persona en el rango (en cualquier sucursal, borrador o publicado). */
    @Query("""
            select s from Shift s join fetch s.membership m
            where m.id = :membershipId and s.workDate between :from and :to
              and s.status <> com.shiftmanager.scheduling.Shift.Status.CANCELLED
            order by s.workDate, s.startsAt
            """)
    List<Shift> findLiveForMember(Long membershipId, LocalDate from, LocalDate to);

    /** Turnos (incluidas vacantes) de los calendarios de una sucursal en el rango. */
    @Query("""
            select s from Shift s left join fetch s.membership m left join fetch m.user left join fetch s.shiftType
            where s.scheduleId in (select sc.id from Schedule sc where sc.branch.id = :branchId)
              and s.workDate between :from and :to
              and s.status <> com.shiftmanager.scheduling.Shift.Status.CANCELLED
            order by s.workDate, s.startsAt
            """)
    List<Shift> findLiveByBranchAndDates(Long branchId, LocalDate from, LocalDate to);

    /** Turnos de esas personas en otros calendarios (p. ej. franqueros en otras sucursales). */
    @Query("""
            select s from Shift s join fetch s.membership m left join fetch s.shiftType
            where m.id in :membershipIds and s.scheduleId <> :scheduleId and s.workDate between :from and :to
              and s.status <> com.shiftmanager.scheduling.Shift.Status.CANCELLED
            order by s.workDate, s.startsAt
            """)
    List<Shift> findElsewhere(Collection<Long> membershipIds, Long scheduleId, LocalDate from, LocalDate to);

    /** Turnos asignados del rango en calendarios de la empresa (publicados, si se pide), opcionalmente de una sucursal o de una persona. */
    @Query("""
            select s from Shift s join fetch s.membership m join fetch m.user left join fetch s.shiftType
            where s.companyId = :companyId and s.workDate between :from and :to
              and s.status <> com.shiftmanager.scheduling.Shift.Status.CANCELLED
              and s.scheduleId in (select sc.id from Schedule sc where sc.companyId = :companyId
                  and (:publishedOnly = false or sc.status = com.shiftmanager.scheduling.Schedule.Status.PUBLISHED)
                  and (:branchId is null or sc.branch.id = :branchId))
              and (:membershipId is null or m.id = :membershipId)
            order by s.workDate, s.startsAt
            """)
    List<Shift> findForCalendar(Long companyId, LocalDate from, LocalDate to, boolean publishedOnly, Long branchId, Long membershipId);

    /** Primer día con turno de trabajo propio publicado desde esa fecha (para avisar «tu próximo turno es…»). */
    @Query("""
            select min(s.workDate) from Shift s where s.membership.id = :membershipId and s.dayOff = false
              and s.status <> com.shiftmanager.scheduling.Shift.Status.CANCELLED
              and s.scheduleId in (select sc.id from Schedule sc where sc.status = com.shiftmanager.scheduling.Schedule.Status.PUBLISHED) and s.workDate >= :from
            """)
    LocalDate nextPublishedWorkDate(Long membershipId, LocalDate from);

    /** Último día con turno de trabajo propio publicado antes de esa fecha. */
    @Query("""
            select max(s.workDate) from Shift s where s.membership.id = :membershipId and s.dayOff = false
              and s.status <> com.shiftmanager.scheduling.Shift.Status.CANCELLED
              and s.scheduleId in (select sc.id from Schedule sc where sc.status = com.shiftmanager.scheduling.Schedule.Status.PUBLISHED) and s.workDate < :before
            """)
    LocalDate lastPublishedWorkDate(Long membershipId, LocalDate before);

    /** Turnos publicados de personas activas que empiezan en (from, to] y todavía no se recordaron (sin ausentes ni de vacaciones). */
    @Query("""
            select s from Shift s join fetch s.membership m join fetch m.user u
            where s.dayOff = false and s.reminderSentAt is null
              and s.status <> com.shiftmanager.scheduling.Shift.Status.CANCELLED
              and s.startsAt > :from and s.startsAt <= :to and m.active = true and u.active = true
              and not exists (select 1 from Absence a where a.membership = m and s.workDate between a.startsOn and a.endsOn
                  and a.status = com.shiftmanager.absence.Absence.Status.CONFIRMED)
              and not exists (select 1 from VacationRequest v where v.membership = m and s.workDate between v.startsOn and v.endsOn
                  and v.status = com.shiftmanager.vacation.VacationRequest.Status.APPROVED)
              and s.scheduleId in (select sc.id from Schedule sc where sc.status = com.shiftmanager.scheduling.Schedule.Status.PUBLISHED)
            order by s.startsAt
            """)
    List<Shift> findDueForReminder(java.time.Instant from, java.time.Instant to);

    @Query("""
            select s from Shift s left join fetch s.membership m left join fetch m.user left join fetch s.shiftType
            where s.id = :id and s.companyId = :companyId
            """)
    Optional<Shift> findInCompany(Long id, Long companyId);

    @Query("""
            select s from Shift s left join fetch s.membership left join fetch s.shiftType
            where s.id = :id and s.scheduleId = :scheduleId
            """)
    Optional<Shift> findInSchedule(Long id, Long scheduleId);

    /** Turnos de trabajo del empleado que se superponen con [start, end), en cualquier sucursal. */
    @Query("""
            select count(s) > 0 from Shift s
            where s.membership.id = :membershipId and s.dayOff = false
              and s.status <> com.shiftmanager.scheduling.Shift.Status.CANCELLED
              and s.startsAt < :end and s.endsAt > :start
              and (:excludeId is null or s.id <> :excludeId)
            """)
    boolean overlaps(Long membershipId, Instant start, Instant end, Long excludeId);

    /** Como overlaps, ignorando varios turnos (los que se intercambian). */
    @Query("""
            select count(s) > 0 from Shift s
            where s.membership.id = :membershipId and s.dayOff = false
              and s.status <> com.shiftmanager.scheduling.Shift.Status.CANCELLED
              and s.startsAt < :end and s.endsAt > :start and s.id not in :excludeIds
            """)
    boolean overlapsExcluding(Long membershipId, Instant start, Instant end, Collection<Long> excludeIds);

    @Query("""
            select s from Shift s
            where s.membership.id = :membershipId and s.workDate = :date
              and s.status <> com.shiftmanager.scheduling.Shift.Status.CANCELLED and s.id not in :excludeIds
            """)
    List<Shift> findOnDateExcluding(Long membershipId, LocalDate date, Collection<Long> excludeIds);

    /** Algún turno (trabajo o franco) del empleado en ese día, en cualquier sucursal. */
    @Query("""
            select s from Shift s
            where s.membership.id = :membershipId and s.workDate = :date
              and s.status <> com.shiftmanager.scheduling.Shift.Status.CANCELLED
              and (:excludeId is null or s.id <> :excludeId)
            """)
    List<Shift> findOthersOnDate(Long membershipId, LocalDate date, Long excludeId);
}
