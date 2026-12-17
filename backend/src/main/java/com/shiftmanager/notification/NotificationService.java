package com.shiftmanager.notification;

import com.shiftmanager.common.error.NotFoundException;
import com.shiftmanager.common.security.CurrentUser;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Objects;

/** Notificaciones dentro de la aplicación (RF-09, primera versión). */
@Service
public class NotificationService {
    private final NotificationRepository repo;

    public NotificationService(NotificationRepository repo) {
        this.repo = repo;
    }

    public record NotificationResponse(Long id, String type, String title, String body, String entityType,
                                       Long entityId, Instant createdAt, boolean read) {
        static NotificationResponse from(Notification n) {
            return new NotificationResponse(n.getId(), n.getType(), n.getTitle(), n.getBody(), n.getEntityType(),
                    n.getEntityId(), n.getCreatedAt(), n.getReadAt() != null);
        }
    }

    /** Se ejecuta dentro de la transacción del caso de uso que la origina. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void notify(Long companyId, Collection<Long> userIds, NotificationType type, String title, String body,
                       String entityType, Long entityId) {
        userIds.stream().filter(Objects::nonNull).distinct()
                .forEach(uid -> repo.save(new Notification(companyId, uid, type, title, body, entityType, entityId)));
    }

    @Transactional(readOnly = true)
    public List<NotificationResponse> latest(CurrentUser cu) {
        return repo.findByCompanyIdAndUserIdOrderByCreatedAtDesc(cu.companyId(), cu.userId(), Limit.of(50))
                .stream().map(NotificationResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public long unreadCount(CurrentUser cu) {
        return repo.countByCompanyIdAndUserIdAndReadAtIsNull(cu.companyId(), cu.userId());
    }

    @Transactional
    public void markRead(CurrentUser cu, Long id) {
        repo.findByIdAndCompanyIdAndUserId(id, cu.companyId(), cu.userId())
                .orElseThrow(() -> new NotFoundException("Notificación no encontrada"))
                .markRead(Instant.now());
    }

    @Transactional
    public void markAllRead(CurrentUser cu) {
        repo.markAllRead(cu.companyId(), cu.userId(), Instant.now());
    }
}
