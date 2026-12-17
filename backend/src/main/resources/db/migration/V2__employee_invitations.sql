-- Fase 2: alta de empleados por invitación.
-- Un usuario invitado no tiene contraseña hasta que acepta la invitación.
ALTER TABLE users ALTER COLUMN password_hash DROP NOT NULL;

CREATE TABLE invitations (
    id              BIGSERIAL PRIMARY KEY,
    company_id      BIGINT       NOT NULL REFERENCES companies (id),
    membership_id   BIGINT       NOT NULL REFERENCES memberships (id),
    token_hash      VARCHAR(64)    NOT NULL UNIQUE,   -- SHA-256 hex; el token en claro nunca se guarda
    expires_at      TIMESTAMPTZ  NOT NULL,
    accepted_at     TIMESTAMPTZ,
    revoked_at      TIMESTAMPTZ,
    created_by      BIGINT       NOT NULL REFERENCES users (id),
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX ix_invitations_membership ON invitations (membership_id);

-- Un código de empleado no se repite dentro de la misma empresa
CREATE UNIQUE INDEX ux_employee_profiles_code ON employee_profiles (company_id, employee_code)
    WHERE employee_code IS NOT NULL;
