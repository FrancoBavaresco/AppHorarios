package com.shiftmanager.absence;

import com.shiftmanager.absence.Absence.Status;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface AbsenceRepository extends JpaRepository<Absence, Long> {
    String FETCH = "select a from Absence a join fetch a.membership m join fetch m.user left join fetch a.branch ";

    @Query(FETCH + "where a.id = :id and a.companyId = :companyId")
    Optional<Absence> findInCompany(Long id, Long companyId);

    @Query(FETCH + "where m.id = :membershipId order by a.startsOn desc, a.id desc")
    List<Absence> findForMember(Long membershipId);

    @Query(FETCH + """
            where a.companyId = :companyId and (:status is null or a.status = :status)
              and (:branchId is null or a.branch.id = :branchId)
            order by a.startsOn desc, a.id desc""")
    List<Absence> search(Long companyId, Status status, Long branchId);

    /** Avisadas o confirmadas de una persona que tocan el rango. */
    @Query(FETCH + """
            where m.id = :membershipId
              and a.status in (com.shiftmanager.absence.Absence.Status.REPORTED, com.shiftmanager.absence.Absence.Status.CONFIRMED)
              and a.startsOn <= :to and a.endsOn >= :from""")
    List<Absence> findOpenForMember(Long membershipId, LocalDate from, LocalDate to);

    /** Confirmadas de esas personas que tocan el rango (planilla, alertas, bloqueo de turnos, horas). */
    @Query(FETCH + """
            where m.id in :membershipIds and a.status = com.shiftmanager.absence.Absence.Status.CONFIRMED
              and a.startsOn <= :to and a.endsOn >= :from
            order by a.startsOn""")
    List<Absence> findConfirmed(Collection<Long> membershipIds, LocalDate from, LocalDate to);
}
