package com.shiftmanager.audit;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Collection;
import java.util.List;

public interface AuditLogRepository extends JpaRepository<AuditLog, Long> {
    long countByActorUserIdAndActionAndCreatedAtAfter(Long actorUserId, String action, java.time.Instant since);

    List<AuditLog> findByCompanyIdOrderByCreatedAtDescIdDesc(Long companyId);

    List<AuditLog> findByCompanyIdAndEntityTypeAndEntityIdOrderByCreatedAtDescIdDesc(Long companyId, String entityType, Long entityId);

    /** Lo de una entidad y lo de sus dependientes (una sucursal y sus calendarios), lo más reciente primero. */
    @Query("""
            select a from AuditLog a where a.companyId = :companyId
              and ((a.entityType = :type and a.entityId = :id) or (a.entityType = :childType and a.entityId in :childIds))
            order by a.createdAt desc, a.id desc
            """)
    List<AuditLog> findWithChildren(Long companyId, String type, Long id, String childType, Collection<Long> childIds, Limit limit);
}
