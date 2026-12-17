package com.shiftmanager.scheduling;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ScheduleVersionRepository extends JpaRepository<ScheduleVersion, Long> {
    List<ScheduleVersion> findByScheduleIdOrderByVersionNumberDesc(Long scheduleId);

    Optional<ScheduleVersion> findByScheduleIdAndVersionNumber(Long scheduleId, int versionNumber);
}
