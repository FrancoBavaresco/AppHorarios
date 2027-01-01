-- Horarios de apertura anteriores de la sucursal: [{"until": "2027-01-09", "plan": {...} o null}], del más viejo al más nuevo.
-- Un cambio vale desde el día en que se hace: los días pasados conservan el horario con el que se trabajó.
alter table branches add column opening_history jsonb not null default '[]';
