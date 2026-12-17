-- Fase 5: horas extras (RF-07) y horas trabajadas registradas (RF-08). Las tablas vienen de V1.

-- Sucursal donde se hicieron las horas (para estadísticas por sucursal)
ALTER TABLE overtime_entries ADD COLUMN branch_id BIGINT REFERENCES branches (id);
UPDATE overtime_entries o SET branch_id = (
    SELECT a.branch_id FROM branch_assignments a WHERE a.membership_id = o.membership_id AND a.end_date IS NULL);
CREATE INDEX ix_overtime_member_date ON overtime_entries (membership_id, work_date);
CREATE INDEX ix_overtime_company_status ON overtime_entries (company_id, status);

ALTER TABLE work_records ADD COLUMN branch_id  BIGINT REFERENCES branches (id);
ALTER TABLE work_records ADD COLUMN notes      VARCHAR(500);
ALTER TABLE work_records ADD COLUMN updated_by BIGINT REFERENCES users (id);
ALTER TABLE work_records ADD COLUMN updated_at TIMESTAMPTZ NOT NULL DEFAULT now();
UPDATE work_records w SET branch_id = (
    SELECT a.branch_id FROM branch_assignments a WHERE a.membership_id = w.membership_id AND a.end_date IS NULL);
-- Un registro por turno; los registros sin turno (horas fuera de planificación) no tienen esta restricción
CREATE UNIQUE INDEX ux_work_records_shift ON work_records (shift_id) WHERE shift_id IS NOT NULL;
CREATE INDEX ix_work_records_member_date ON work_records (membership_id, work_date);
