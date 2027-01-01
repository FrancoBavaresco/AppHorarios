package com.shiftmanager.branch;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface SpecialHoursRepository extends JpaRepository<SpecialHours, Long> {
    List<SpecialHours> findByCompanyIdOrderByIdAsc(Long companyId);

    Optional<SpecialHours> findByIdAndCompanyId(Long id, Long companyId);

    Optional<SpecialHours> findByCompanyIdAndNameIgnoreCase(Long companyId, String name);
}
