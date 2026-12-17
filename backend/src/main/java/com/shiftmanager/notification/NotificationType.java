package com.shiftmanager.notification;

/** RF-09. Se amplía en las fases de intercambios y horas extras. */
public enum NotificationType {
    SCHEDULE_PUBLISHED,
    SHIFT_CHANGED,
    SWAP_REQUESTED,
    SWAP_PEER_ACCEPTED,
    SWAP_PEER_REJECTED,
    SWAP_APPROVED,
    SWAP_REJECTED,
    SWAP_CANCELLED,
    SWAP_INVALIDATED
}
