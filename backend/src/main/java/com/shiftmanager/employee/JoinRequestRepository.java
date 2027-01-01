package com.shiftmanager.employee;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface JoinRequestRepository extends JpaRepository<JoinRequest, Long> {
    @Query("""
            select r from JoinRequest r join fetch r.user u
            where r.company.id = :companyId and r.status = com.shiftmanager.employee.JoinRequest.Status.PENDING
            order by r.createdAt
            """)
    List<JoinRequest> findPending(Long companyId);

    @Query("select r from JoinRequest r join fetch r.user join fetch r.company where r.id = :id and r.company.id = :companyId")
    Optional<JoinRequest> findInCompany(Long id, Long companyId);

    @Query("""
            select r from JoinRequest r join fetch r.company
            where r.user.id = :userId and r.status = com.shiftmanager.employee.JoinRequest.Status.PENDING
            """)
    List<JoinRequest> findPendingByUser(Long userId);

    long countByCompanyIdAndStatus(Long companyId, JoinRequest.Status status);

    boolean existsByCompanyIdAndUserIdAndStatus(Long companyId, Long userId, JoinRequest.Status status);
}
