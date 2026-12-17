package com.shiftmanager.notification;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Notificaciones por correo. mailFrom: remitente (por defecto el usuario SMTP). reminderLeadHours: cuántas horas
 * antes del turno se avisa (0 = sin recordatorios). reminderInterval: cada cuánto se buscan turnos por avisar.
 */
@ConfigurationProperties(prefix = "app.notifications")
public record NotificationProperties(String mailFrom, int reminderLeadHours, Duration reminderInterval) {}
