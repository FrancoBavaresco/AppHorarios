package com.shiftmanager.branch;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface BranchAssignmentRepository extends JpaRepository<BranchAssignment, Long> {

    @Query("select a from BranchAssignment a join fetch a.branch where a.membership.id = :membershipId and a.endDate is null")
    Optional<BranchAssignment> findCurrent(Long membershipId);

    @Query("select a from BranchAssignment a join fetch a.branch where a.membership.id = :membershipId order by a.startDate desc, a.id desc")
    List<BranchAssignment> findHistory(Long membershipId);

    @Query("select a from BranchAssignment a join fetch a.branch where a.companyId = :companyId and a.endDate is null")
    List<BranchAssignment> findCurrentByCompany(Long companyId);

    /** Sucursal base de cada persona de la empresa en esa fecha. */
    @Query("""
            select a from BranchAssignment a join fetch a.branch
            where a.companyId = :companyId and a.startDate <= :date and (a.endDate is null or a.endDate >= :date)
            """)
    List<BranchAssignment> findByCompanyOn(Long companyId, LocalDate date);

    /** Asignaciones a la sucursal que se superponen con [from, to]. */
    @Query("""
            select a from BranchAssignment a join fetch a.membership m join fetch m.user
            where a.branch.id = :branchId and a.startDate <= :to and (a.endDate is null or a.endDate >= :from)
            """)
    List<BranchAssignment> findByBranchDuring(Long branchId, LocalDate from, LocalDate to);

    /** Personal activo que trabaja en la sucursal desde esa fecha, aunque ya tenga programado irse. */
    @Query("""
            select count(distinct a.membership.id) from BranchAssignment a
            where a.branch.id = :branchId and a.membership.active = true and (a.endDate is null or a.endDate >= :date)
            """)
    long countActiveFrom(Long branchId, LocalDate date);

    @Query("select count(a) from BranchAssignment a where a.branch.id = :branchId and a.endDate is null and a.membership.active = true")
    long countActiveCurrent(Long branchId);
}
