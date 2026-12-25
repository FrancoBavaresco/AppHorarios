package com.shiftmanager.audit;

import com.shiftmanager.auth.User;
import com.shiftmanager.auth.UserRepository;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.Collection;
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
        Map<Long, String> names = actors(logs);
        return logs.stream().map(l -> entry(l, names)).toList();
    }

    /** Movimiento de una entidad (childId nulo) o de una dependiente. */
    public record ChildEntry(Long childId, AuditEntry entry) {}

    @Transactional(readOnly = true)
    public List<ChildEntry> history(Long companyId, String type, Long id, String childType, Collection<Long> childIds, int limit) {
        List<AuditLog> logs = repo.findWithChildren(companyId, type, id, childType, childIds, Limit.of(limit));
        Map<Long, String> names = actors(logs);
        return logs.stream().map(l -> new ChildEntry(l.getEntityType().equals(childType) ? l.getEntityId() : null, entry(l, names))).toList();
    }

    private static AuditEntry entry(AuditLog l, Map<Long, String> names) {
        return new AuditEntry(l.getCreatedAt(), l.getAction(), names.get(l.getActorUserId()), l.getDetails());
    }

    private Map<Long, String> actors(List<AuditLog> logs) {
        Set<Long> actorIds = logs.stream().map(AuditLog::getActorUserId).filter(Objects::nonNull).collect(Collectors.toSet());
        return users.findAllById(actorIds).stream()
                .collect(Collectors.toMap(User::getId, u -> u.getFirstName() + " " + u.getLastName()));
    }
}
