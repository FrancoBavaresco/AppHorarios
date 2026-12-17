package com.shiftmanager.statistics;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface WorkRecordRepository extends JpaRepository<WorkRecord, Long> {
    String FETCH = "select w from WorkRecord w join fetch w.membership m join fetch m.user left join fetch w.branch left join fetch w.shift ";

    @Query(FETCH + "where w.id = :id and w.companyId = :companyId")
    Optional<WorkRecord> findInCompany(Long id, Long companyId);

    @Query(FETCH + """
            where w.companyId = :companyId and w.workDate between :from and :to
              and (:branchId is null or w.branch.id = :branchId)
              and (:membershipId is null or m.id = :membershipId)
            order by w.workDate, w.startsAt
            """)
    List<WorkRecord> search(Long companyId, LocalDate from, LocalDate to, Long branchId, Long membershipId);

    boolean existsByShiftId(Long shiftId);

    boolean existsByShiftIdAndSegment(Long shiftId, int segment);

    @Query("""
            select count(w) > 0 from WorkRecord w
            where w.membership.id = :membershipId and w.startsAt < :end and (w.endsAt is null or w.endsAt > :start)
              and (:excludeId is null or w.id <> :excludeId)
            """)
    boolean overlaps(Long membershipId, Instant start, Instant end, Long excludeId);

    @Query(FETCH + "where m.id = :membershipId and w.endsAt is null")
    Optional<WorkRecord> findOpen(Long membershipId);
}
