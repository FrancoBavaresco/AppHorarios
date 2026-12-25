package com.shiftmanager.scheduling;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface ScheduleVersionRepository extends JpaRepository<ScheduleVersion, Long> {
    Optional<ScheduleVersion> findFirstByScheduleIdOrderByVersionNumberDesc(Long scheduleId);

    /** Lista de versiones sin leer la copia guardada (puede pesar cientos de KB cada una). */
    record Head(int versionNumber, Instant publishedAt, Long publishedBy, String changeSummary) {}

    @Query("""
            select new com.shiftmanager.scheduling.ScheduleVersionRepository$Head(v.versionNumber, v.publishedAt, v.publishedBy, v.changeSummary)
            from ScheduleVersion v where v.scheduleId = :scheduleId order by v.versionNumber desc
            """)
    List<Head> findHeads(Long scheduleId);

    Optional<ScheduleVersion> findByScheduleIdAndVersionNumber(Long scheduleId, int versionNumber);
}
