package com.shiftmanager.employee;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface MembershipRepository extends JpaRepository<Membership, Long> {

    @Query("""
            select m from Membership m join fetch m.user u join fetch m.company c
            where u.id = :userId and c.id = :companyId
              and m.active = true and u.active = true and c.active = true
            """)
    Optional<Membership> findActive(Long userId, Long companyId);

    @Query("""
            select m from Membership m join fetch m.company c
            where m.user.id = :userId and m.active = true and c.active = true
            order by m.createdAt, m.id
            """)
    List<Membership> findActiveByUser(Long userId);

    @Query("""
            select m from Membership m join fetch m.user u
            where m.company.id = :companyId
            order by u.lastName, u.firstName
            """)
    List<Membership> findByCompany(Long companyId);

    @Query("""
            select m from Membership m join fetch m.user join fetch m.company
            where m.id = :id and m.company.id = :companyId
            """)
    Optional<Membership> findInCompany(Long id, Long companyId);

    @Query("""
            select count(m) from Membership m
            where m.company.id = :companyId and m.role in (com.shiftmanager.employee.Role.MANAGER, com.shiftmanager.employee.Role.OWNER)
              and m.active = true and m.user.active = true
            """)
    long countActiveManagers(Long companyId);

    @Query("""
            select m from Membership m join fetch m.user u
            where m.company.id = :companyId and m.role in (com.shiftmanager.employee.Role.MANAGER, com.shiftmanager.employee.Role.OWNER)
              and m.active = true and u.active = true
            """)
    List<Membership> findActiveManagers(Long companyId);

    @Query("select count(m) from Membership m where m.user.id = :userId")
    long countByUser(Long userId);

    boolean existsByCompanyIdAndUserId(Long companyId, Long userId);
}
