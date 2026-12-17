package com.shiftmanager.scheduling;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ScheduleRepository extends JpaRepository<Schedule, Long> {
    List<Schedule> findByCompanyIdOrderByYearDescMonthDesc(Long companyId);

    Optional<Schedule> findByIdAndCompanyId(Long id, Long companyId);

    Optional<Schedule> findByCompanyIdAndYearAndMonth(Long companyId, short year, short month);
}
