-- Cuándo se modificó por última vez un turno ya publicado (lo ve el empleado: «Modificado el …»).
alter table shifts add column modified_at timestamptz;

-- Turnos modificados antes de esta versión: la fecha sale del historial del calendario
update shifts s set modified_at = a.at
from (select (details ->> 'shiftId')::bigint as shift_id, max(created_at) as at
      from audit_logs where action = 'SHIFT_UPDATED' and details ? 'shiftId'
      group by 1) a
where a.shift_id = s.id;
