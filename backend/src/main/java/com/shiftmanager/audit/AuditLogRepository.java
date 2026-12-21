package com.shiftmanager.audit;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AuditLogRepository extends JpaRepository<AuditLog, Long> {
    List<AuditLog> findByCompanyIdOrderByCreatedAtDescIdDesc(Long companyId);

    List<AuditLog> findByCompanyIdAndEntityTypeAndEntityIdOrderByCreatedAtDescIdDesc(Long companyId, String entityType, Long entityId);
}
