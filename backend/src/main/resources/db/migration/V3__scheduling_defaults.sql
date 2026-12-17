-- Fase 3: tipos de turno por defecto para las empresas existentes
-- (las empresas nuevas los reciben al registrarse, ver ShiftTypeService.createDefaults).
INSERT INTO shift_types (company_id, name, color, default_start, default_end, is_day_off)
SELECT c.id, t.name, t.color, t.default_start, t.default_end, t.is_day_off
FROM companies c
CROSS JOIN (VALUES
    ('Mañana', '#f59e0b', TIME '06:00', TIME '14:00', FALSE),
    ('Tarde',  '#3b82f6', TIME '14:00', TIME '22:00', FALSE),
    ('Noche',  '#6366f1', TIME '22:00', TIME '06:00', FALSE),
    ('Franco', '#94a3b8', NULL,         NULL,         TRUE)
) AS t(name, color, default_start, default_end, is_day_off)
ON CONFLICT (company_id, name) DO NOTHING;

-- Búsquedas de superposición por empleado
CREATE INDEX ix_shifts_member_starts ON shifts (membership_id, starts_at) WHERE status <> 'CANCELLED';
CREATE INDEX ix_schedule_versions_schedule ON schedule_versions (schedule_id, version_number DESC);
