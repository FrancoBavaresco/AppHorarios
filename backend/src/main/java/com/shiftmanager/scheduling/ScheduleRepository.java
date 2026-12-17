package com.shiftmanager.scheduling;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface ScheduleRepository extends JpaRepository<Schedule, Long> {
    @Query("select s from Schedule s join fetch s.branch where s.companyId = :companyId order by s.year desc, s.month desc, s.branch.name")
    List<Schedule> findByCompany(Long companyId);

    @Query("select s from Schedule s join fetch s.branch where s.companyId = :companyId and s.branch.id = :branchId order by s.year desc, s.month desc")
    List<Schedule> findByBranch(Long companyId, Long branchId);

    Optional<Schedule> findByIdAndCompanyId(Long id, Long companyId);

    @Query("select s from Schedule s where s.branch.id = :branchId and s.year = :year and s.month = :month")
    Optional<Schedule> findByBranchAndPeriod(Long branchId, short year, short month);

    @Query("select s from Schedule s join fetch s.branch where s.companyId = :companyId and s.year = :year and s.month = :month")
    List<Schedule> findByCompanyAndPeriod(Long companyId, short year, short month);
}
