package com.shiftmanager.vacation;

import com.shiftmanager.vacation.VacationRequest.Status;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface VacationRequestRepository extends JpaRepository<VacationRequest, Long> {
    String FETCH = "select r from VacationRequest r join fetch r.membership m join fetch m.user join fetch r.branch join fetch r.period ";

    @Query(FETCH + "where r.id = :id and r.companyId = :companyId")
    Optional<VacationRequest> findInCompany(Long id, Long companyId);

    @Query(FETCH + "where m.id = :membershipId order by r.startsOn desc")
    List<VacationRequest> findForMember(Long membershipId);

    @Query(FETCH + """
            where r.companyId = :companyId and (:status is null or r.status = :status)
              and (:branchId is null or r.branch.id = :branchId)
            order by r.startsOn desc, r.id desc""")
    List<VacationRequest> search(Long companyId, Status status, Long branchId);

    /** Pedidos pendientes o aprobados de una sucursal que tocan el rango (ocupan lugar). */
    @Query(FETCH + """
            where r.branch.id = :branchId and r.status in (com.shiftmanager.vacation.VacationRequest.Status.PENDING, com.shiftmanager.vacation.VacationRequest.Status.APPROVED)
              and r.startsOn <= :to and r.endsOn >= :from
            order by r.startsOn""")
    List<VacationRequest> findOpenInBranch(Long branchId, LocalDate from, LocalDate to);

    /** Pedidos pendientes o aprobados de una persona que tocan el rango. */
    @Query(FETCH + """
            where m.id = :membershipId and r.status in (com.shiftmanager.vacation.VacationRequest.Status.PENDING, com.shiftmanager.vacation.VacationRequest.Status.APPROVED)
              and r.startsOn <= :to and r.endsOn >= :from""")
    List<VacationRequest> findOpenForMember(Long membershipId, LocalDate from, LocalDate to);

    /** Vacaciones aprobadas de esas personas que tocan el rango (planilla, alertas, bloqueo de turnos). */
    @Query(FETCH + """
            where m.id in :membershipIds and r.status = com.shiftmanager.vacation.VacationRequest.Status.APPROVED
              and r.startsOn <= :to and r.endsOn >= :from
            order by r.startsOn""")
    List<VacationRequest> findApproved(Collection<Long> membershipIds, LocalDate from, LocalDate to);
}
