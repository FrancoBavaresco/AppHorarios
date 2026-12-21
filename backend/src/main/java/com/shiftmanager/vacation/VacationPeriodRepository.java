package com.shiftmanager.vacation;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface VacationPeriodRepository extends JpaRepository<VacationPeriod, Long> {
    @Query("select p from VacationPeriod p left join fetch p.branch where p.id = :id and p.companyId = :companyId")
    Optional<VacationPeriod> findInCompany(Long id, Long companyId);

    @Query("select p from VacationPeriod p left join fetch p.branch where p.companyId = :companyId order by p.startsOn desc, p.id desc")
    List<VacationPeriod> findByCompany(Long companyId);
}
