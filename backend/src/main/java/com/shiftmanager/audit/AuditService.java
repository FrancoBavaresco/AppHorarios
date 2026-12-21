package com.shiftmanager.audit;

import com.shiftmanager.auth.User;
import com.shiftmanager.auth.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class AuditService {
    private final AuditLogRepository repo;
    private final UserRepository users;
    private final JsonMapper json;

    public AuditService(AuditLogRepository repo, UserRepository users, JsonMapper json) {
        this.repo = repo;
        this.users = users;
        this.json = json;
    }

    /** Entrada de historial lista para mostrar: quién hizo qué y cuándo (RF-10). */
    public record AuditEntry(Instant at, String action, String actorName, String details) {}

    /** Se registra dentro de la transacción del caso de uso: si la operación falla, no queda auditada. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void record(Long companyId, Long actorUserId, String action, String entityType, Long entityId,
                       Map<String, ?> details) {
        String payload = details == null || details.isEmpty() ? null : json.writeValueAsString(details);
        repo.save(new AuditLog(companyId, actorUserId, action, entityType, entityId, payload));
    }

    /** Historial de una entidad dentro de una empresa, del más reciente al más antiguo. */
    @Transactional(readOnly = true)
    public List<AuditEntry> history(Long companyId, String entityType, Long entityId) {
        List<AuditLog> logs = repo.findByCompanyIdAndEntityTypeAndEntityIdOrderByCreatedAtDescIdDesc(companyId, entityType, entityId);
        Set<Long> actorIds = logs.stream().map(AuditLog::getActorUserId).filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, String> names = users.findAllById(actorIds).stream()
                .collect(Collectors.toMap(User::getId, u -> u.getFirstName() + " " + u.getLastName()));
        return logs.stream()
                .map(l -> new AuditEntry(l.getCreatedAt(), l.getAction(), names.get(l.getActorUserId()), l.getDetails()))
                .toList();
    }
}
