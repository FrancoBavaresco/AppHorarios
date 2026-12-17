package com.shiftmanager.employee;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface EmployeeProfileRepository extends JpaRepository<EmployeeProfile, Long> {
    Optional<EmployeeProfile> findByMembershipId(Long membershipId);

    List<EmployeeProfile> findByCompanyId(Long companyId);

    @Query("""
            select count(p) > 0 from EmployeeProfile p
            where p.companyId = :companyId and lower(p.employeeCode) = lower(:code)
              and (:excludeMembershipId is null or p.membership.id <> :excludeMembershipId)
            """)
    boolean codeTaken(Long companyId, String code, Long excludeMembershipId);
}
