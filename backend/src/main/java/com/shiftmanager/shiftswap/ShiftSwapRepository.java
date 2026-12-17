package com.shiftmanager.shiftswap;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ShiftSwapRepository extends JpaRepository<ShiftSwap, Long> {

    String FETCH = """
            select w from ShiftSwap w
              join fetch w.requester r join fetch r.user
              join fetch w.target t join fetch t.user
              join fetch w.requesterShift rs left join fetch rs.shiftType
              join fetch w.targetShift ts left join fetch ts.shiftType
            """;

    @Query(FETCH + " where w.id = :id and w.companyId = :companyId")
    Optional<ShiftSwap> findInCompany(Long id, Long companyId);

    @Query(FETCH + " where w.companyId = :companyId and (r.id = :membershipId or t.id = :membershipId) order by w.createdAt desc")
    List<ShiftSwap> findForMember(Long companyId, Long membershipId);

    @Query(FETCH + " where w.companyId = :companyId and w.status in :statuses order by w.createdAt desc")
    List<ShiftSwap> findByStatus(Long companyId, Collection<ShiftSwap.Status> statuses);

    @Query(FETCH + " where w.companyId = :companyId order by w.createdAt desc limit 200")
    List<ShiftSwap> findRecent(Long companyId);

    /** Solicitudes abiertas que involucran alguno de esos turnos. */
    @Query(FETCH + """
             where w.status in (com.shiftmanager.shiftswap.ShiftSwap.Status.PENDING_PEER, com.shiftmanager.shiftswap.ShiftSwap.Status.PENDING_MANAGER)
               and (rs.id in :shiftIds or ts.id in :shiftIds)
            """)
    List<ShiftSwap> findOpenInvolving(Collection<Long> shiftIds);
}
