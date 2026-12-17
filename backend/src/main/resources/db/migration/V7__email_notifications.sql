-- Notificaciones por correo: preferencia de cada usuario y control de recordatorios de turno ya enviados.
ALTER TABLE users ADD COLUMN email_notifications BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE shifts ADD COLUMN reminder_sent_at TIMESTAMPTZ;
CREATE INDEX ix_shifts_reminder_pending ON shifts (starts_at) WHERE reminder_sent_at IS NULL AND is_day_off = FALSE;
