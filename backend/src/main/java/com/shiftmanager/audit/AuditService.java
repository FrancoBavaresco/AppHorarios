package com.shiftmanager.audit;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.util.Map;

@Service
public class AuditService {
    private final AuditLogRepository repo;
    private final JsonMapper json;

    public AuditService(AuditLogRepository repo, JsonMapper json) {
        this.repo = repo;
        this.json = json;
    }

    /** Se registra dentro de la transacción del caso de uso: si la operación falla, no queda auditada. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void record(Long companyId, Long actorUserId, String action, String entityType, Long entityId,
                       Map<String, ?> details) {
        String payload = details == null || details.isEmpty() ? null : json.writeValueAsString(details);
        repo.save(new AuditLog(companyId, actorUserId, action, entityType, entityId, payload));
    }
}
