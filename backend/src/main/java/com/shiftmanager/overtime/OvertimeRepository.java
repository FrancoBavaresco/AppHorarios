package com.shiftmanager.overtime;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface OvertimeRepository extends JpaRepository<OvertimeEntry, Long> {
    String FETCH = "select o from OvertimeEntry o join fetch o.membership m join fetch m.user left join fetch o.branch ";

    @Query(FETCH + "where o.id = :id and o.companyId = :companyId")
    Optional<OvertimeEntry> findInCompany(Long id, Long companyId);

    @Query(FETCH + "where m.id = :membershipId order by o.workDate desc, o.startsAt desc")
    List<OvertimeEntry> findForMember(Long membershipId);

    /** Encargados: filtros opcionales por estado, persona, sucursal y fechas. */
    @Query(FETCH + """
            where o.companyId = :companyId
              and (:status is null or o.status = :status)
              and (:membershipId is null or m.id = :membershipId)
              and (:branchId is null or o.branch.id = :branchId)
              and (cast(:from as date) is null or o.workDate >= :from)
              and (cast(:to as date) is null or o.workDate <= :to)
            order by o.workDate desc, o.startsAt desc
            """)
    List<OvertimeEntry> search(Long companyId, OvertimeEntry.Status status, Long membershipId, Long branchId,
                               LocalDate from, LocalDate to);

    /** Otra hora extra pendiente o aprobada de la persona que se superpone con [start, end). */
    @Query("""
            select count(o) > 0 from OvertimeEntry o
            where o.membership.id = :membershipId and o.startsAt < :end and o.endsAt > :start
              and o.status in (com.shiftmanager.overtime.OvertimeEntry.Status.PENDING,
                               com.shiftmanager.overtime.OvertimeEntry.Status.APPROVED)
              and (:excludeId is null or o.id <> :excludeId)
            """)
    boolean overlaps(Long membershipId, Instant start, Instant end, Long excludeId);

    /** Horas extras aprobadas de la persona que se superponen con [start, end): no se le puede poner un turno encima. */
    @Query("""
            select count(o) > 0 from OvertimeEntry o
            where o.membership.id = :membershipId and o.startsAt < :end and o.endsAt > :start
              and o.status = com.shiftmanager.overtime.OvertimeEntry.Status.APPROVED
            """)
    boolean overlapsApproved(Long membershipId, Instant start, Instant end);

    /** Aprobadas de la persona en esos días: no se aprueban vacaciones ni se confirma una ausencia encima. */
    @Query(FETCH + """
            where m.id = :membershipId and o.workDate between :from and :to
              and o.status = com.shiftmanager.overtime.OvertimeEntry.Status.APPROVED
            order by o.startsAt""")
    List<OvertimeEntry> findApproved(Long membershipId, LocalDate from, LocalDate to);

    long countByCompanyIdAndStatus(Long companyId, OvertimeEntry.Status status);
}
