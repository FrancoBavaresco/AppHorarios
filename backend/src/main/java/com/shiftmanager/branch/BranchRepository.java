package com.shiftmanager.branch;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface BranchRepository extends JpaRepository<Branch, Long> {
    List<Branch> findByCompanyIdOrderByActiveDescNameAsc(Long companyId);

    List<Branch> findByCompanyIdAndActiveTrueOrderByNameAsc(Long companyId);

    Optional<Branch> findByIdAndCompanyId(Long id, Long companyId);

    @Query("select count(b) > 0 from Branch b where b.companyId = :companyId and lower(b.name) = lower(:name) and (:excludeId is null or b.id <> :excludeId)")
    boolean nameTaken(Long companyId, String name, Long excludeId);
}
