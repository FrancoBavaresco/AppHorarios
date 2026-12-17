-- Horario cortado: un turno con dos tramos (p. ej. 09–13 y 17–21). Se guarda como un turno de 09 a 21 con una pausa
-- de 13 a 17: entrada 1 = starts_at, salida 1 = break_starts_at, entrada 2 = break_ends_at, salida 2 = ends_at.
ALTER TABLE shifts ADD COLUMN break_starts_at TIMESTAMPTZ;
ALTER TABLE shifts ADD COLUMN break_ends_at TIMESTAMPTZ;
ALTER TABLE shifts ADD CONSTRAINT ck_shift_break CHECK (
    (break_starts_at IS NULL AND break_ends_at IS NULL)
    OR (NOT is_day_off AND break_starts_at > starts_at AND break_ends_at > break_starts_at AND ends_at > break_ends_at));

-- Tipos de turno cortados: pausa por defecto
ALTER TABLE shift_types ADD COLUMN default_break_start TIME;
ALTER TABLE shift_types ADD COLUMN default_break_end TIME;

INSERT INTO shift_types (company_id, name, color, default_start, default_end, default_break_start, default_break_end, is_day_off)
SELECT c.id, 'Cortado', '#14b8a6', TIME '09:00', TIME '21:00', TIME '13:00', TIME '17:00', FALSE
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM shift_types t WHERE t.company_id = c.id AND lower(t.name) = 'cortado');

-- Fichajes: un turno cortado admite un registro por tramo
ALTER TABLE work_records ADD COLUMN segment INTEGER NOT NULL DEFAULT 1 CHECK (segment IN (1, 2));
DROP INDEX ux_work_records_shift;
CREATE UNIQUE INDEX ux_work_records_shift_segment ON work_records (shift_id, segment) WHERE shift_id IS NOT NULL;
