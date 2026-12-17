package com.shiftmanager.notification;

/** RF-09: tipos de notificación (en la app y, si la persona lo eligió, también por correo). */
public enum NotificationType {
    SCHEDULE_PUBLISHED,
    SHIFT_CHANGED,
    SWAP_REQUESTED,
    SWAP_PEER_ACCEPTED,
    SWAP_PEER_REJECTED,
    SWAP_APPROVED,
    SWAP_REJECTED,
    SWAP_CANCELLED,
    SWAP_INVALIDATED,
    OVERTIME_REQUESTED,
    OVERTIME_APPROVED,
    OVERTIME_REJECTED,
    OVERTIME_RECORDED,
    OVERTIME_CANCELLED,
    SHIFT_REMINDER,
    JOIN_REQUESTED,
    JOIN_APPROVED
}
