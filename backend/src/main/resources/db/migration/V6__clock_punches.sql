-- Fichajes: marcación de entrada/salida (CLOCK) e importación de archivos (IMPORT) sobre work_records.
-- Un fichaje con entrada y sin salida queda abierto (ends_at NULL) hasta que la persona marca la salida.
ALTER TABLE work_records ALTER COLUMN ends_at DROP NOT NULL;
ALTER TABLE work_records DROP CONSTRAINT work_records_source_check;
ALTER TABLE work_records ADD CONSTRAINT ck_work_record_source CHECK (source IN ('MANUAL', 'IMPORT', 'CLOCK'));
-- A lo sumo un fichaje abierto por persona
CREATE UNIQUE INDEX ux_work_records_open ON work_records (membership_id) WHERE ends_at IS NULL;
