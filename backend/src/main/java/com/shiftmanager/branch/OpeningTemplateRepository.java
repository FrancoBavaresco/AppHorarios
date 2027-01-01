package com.shiftmanager.branch;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface OpeningTemplateRepository extends JpaRepository<OpeningTemplate, Long> {
    List<OpeningTemplate> findByCompanyIdOrderByNameAsc(Long companyId);

    Optional<OpeningTemplate> findByIdAndCompanyId(Long id, Long companyId);

    Optional<OpeningTemplate> findByCompanyIdAndNameIgnoreCase(Long companyId, String name);
}
