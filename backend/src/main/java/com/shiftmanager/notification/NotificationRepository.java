package com.shiftmanager.notification;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface NotificationRepository extends JpaRepository<Notification, Long> {
    List<Notification> findByCompanyIdAndUserIdOrderByCreatedAtDesc(Long companyId, Long userId, Limit limit);

    long countByCompanyIdAndUserIdAndReadAtIsNull(Long companyId, Long userId);

    @Query("select distinct n.userId from Notification n where n.companyId = :companyId and n.type = :type and n.readAt is null and n.createdAt > :since")
    List<Long> findUsersWithUnread(Long companyId, String type, Instant since);

    Optional<Notification> findByIdAndCompanyIdAndUserId(Long id, Long companyId, Long userId);

    @Modifying
    @Query("update Notification n set n.readAt = :now where n.companyId = :companyId and n.userId = :userId and n.readAt is null")
    int markAllRead(Long companyId, Long userId, Instant now);
}
