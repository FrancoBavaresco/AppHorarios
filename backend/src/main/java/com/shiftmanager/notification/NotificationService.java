package com.shiftmanager.notification;

import com.shiftmanager.auth.User;
import com.shiftmanager.auth.UserRepository;
import com.shiftmanager.common.error.NotFoundException;
import com.shiftmanager.common.security.CurrentUser;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Objects;

/** Notificaciones (RF-09): se guardan en la app y {@link EmailNotifier} las copia por correo a quien lo eligió. */
@Service
public class NotificationService {
    private final NotificationRepository repo;
    private final ApplicationEventPublisher events;
    private final UserRepository users;
    private final Mailer mailer;

    public NotificationService(NotificationRepository repo, ApplicationEventPublisher events, UserRepository users, Mailer mailer) {
        this.repo = repo;
        this.events = events;
        this.users = users;
        this.mailer = mailer;
    }

    /** mailEnabled: si el servidor tiene el correo configurado (si no, la preferencia no tiene efecto). */
    public record Preferences(boolean emailNotifications, boolean mailEnabled) {}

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
        List<Long> ids = userIds.stream().filter(Objects::nonNull).distinct().toList();
        ids.forEach(uid -> repo.save(new Notification(companyId, uid, type, title, body, entityType, entityId)));
        if (!ids.isEmpty()) events.publishEvent(new EmailNotifier.NotificationsCreated(companyId, ids, type, title, body, entityType, entityId));
    }

    /** De estas personas, las que no tienen ya un aviso reciente de este tipo sin leer (para no repetirlo en cada caso). */
    @Transactional(readOnly = true)
    public List<Long> withoutUnread(Long companyId, List<Long> userIds, NotificationType type, java.time.Duration recent) {
        List<Long> warned = repo.findUsersWithUnread(companyId, type.name(), Instant.now().minus(recent));
        return userIds.stream().filter(id -> !warned.contains(id)).toList();
    }

    @Transactional(readOnly = true)
    public Preferences preferences(CurrentUser cu) {
        return new Preferences(user(cu).isEmailNotifications(), mailer.enabled());
    }

    @Transactional
    public Preferences updatePreferences(CurrentUser cu, boolean emailNotifications) {
        user(cu).setEmailNotifications(emailNotifications);
        return new Preferences(emailNotifications, mailer.enabled());
    }

    private User user(CurrentUser cu) {
        return users.findById(cu.userId()).orElseThrow(() -> new NotFoundException("Usuario no encontrado"));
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
