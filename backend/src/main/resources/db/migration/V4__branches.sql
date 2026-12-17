-- =====================================================================
-- Sucursales: cada empresa tiene una o más sucursales con su personal
-- y sus calendarios. Los franqueros trabajan en varias sucursales.
-- =====================================================================

CREATE TABLE branches (
    id          BIGSERIAL PRIMARY KEY,
    company_id  BIGINT       NOT NULL REFERENCES companies (id),
    name        VARCHAR(100) NOT NULL,
    address     VARCHAR(255),
    active      BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX ux_branches_company_name ON branches (company_id, lower(name));

-- Sucursal base de cada empleado con historial de traslados (rotaciones).
-- end_date NULL = asignación vigente.
CREATE TABLE branch_assignments (
    id             BIGSERIAL PRIMARY KEY,
    company_id     BIGINT      NOT NULL REFERENCES companies (id),
    membership_id  BIGINT      NOT NULL REFERENCES memberships (id),
    branch_id      BIGINT      NOT NULL REFERENCES branches (id),
    start_date     DATE        NOT NULL,
    end_date       DATE,
    created_by     BIGINT      REFERENCES users (id),
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_assignment_dates CHECK (end_date IS NULL OR end_date >= start_date)
);
CREATE INDEX ix_assignments_membership ON branch_assignments (membership_id, start_date);
CREATE INDEX ix_assignments_branch ON branch_assignments (branch_id, start_date);
CREATE UNIQUE INDEX ux_assignments_current ON branch_assignments (membership_id) WHERE end_date IS NULL;

-- Franquero: cubre francos en distintas sucursales.
ALTER TABLE employee_profiles ADD COLUMN is_floater BOOLEAN NOT NULL DEFAULT FALSE;

-- Calendarios por sucursal
ALTER TABLE schedules ADD COLUMN branch_id BIGINT REFERENCES branches (id);

-- Turnos vacantes (sin empleado), p. ej. al copiar desde otra sucursal
ALTER TABLE shifts ALTER COLUMN membership_id DROP NOT NULL;
ALTER TABLE shifts ADD CONSTRAINT ck_vacant_not_day_off CHECK (membership_id IS NOT NULL OR NOT is_day_off);

-- ---------- Migración de datos existentes ----------
INSERT INTO branches (company_id, name) SELECT id, 'Sucursal principal' FROM companies;

UPDATE schedules s SET branch_id = b.id FROM branches b WHERE b.company_id = s.company_id;

INSERT INTO branch_assignments (company_id, membership_id, branch_id, start_date)
SELECT m.company_id, m.id, b.id, (m.created_at AT TIME ZONE 'UTC')::date
FROM memberships m JOIN branches b ON b.company_id = m.company_id;

ALTER TABLE schedules ALTER COLUMN branch_id SET NOT NULL;
ALTER TABLE schedules DROP CONSTRAINT ux_schedules_company_period;
ALTER TABLE schedules ADD CONSTRAINT ux_schedules_branch_period UNIQUE (branch_id, year, month);
CREATE INDEX ix_schedules_company_branch ON schedules (company_id, branch_id);
