-- Link para sumarse a la empresa (con aprobación del encargado) e inicio de sesión con Google.

-- Cuenta de Google vinculada (claim "sub" del ID token)
ALTER TABLE users ADD COLUMN google_subject VARCHAR(255);
CREATE UNIQUE INDEX ux_users_google_subject ON users (google_subject) WHERE google_subject IS NOT NULL;

-- Código del link de unión: se comparte por fuera (WhatsApp, etc.); regenerarlo invalida el anterior
ALTER TABLE companies ADD COLUMN join_code VARCHAR(64);
ALTER TABLE companies ADD COLUMN join_enabled BOOLEAN NOT NULL DEFAULT TRUE;
CREATE UNIQUE INDEX ux_companies_join_code ON companies (join_code) WHERE join_code IS NOT NULL;

CREATE TABLE join_requests (
    id           BIGSERIAL PRIMARY KEY,
    company_id   BIGINT      NOT NULL REFERENCES companies (id),
    user_id      BIGINT      NOT NULL REFERENCES users (id),
    status       VARCHAR(20) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
    via          VARCHAR(20) NOT NULL CHECK (via IN ('GOOGLE', 'PASSWORD')),
    reviewed_by  BIGINT      REFERENCES users (id),
    reviewed_at  TIMESTAMPTZ,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at   TIMESTAMPTZ NOT NULL DEFAULT now()
);
-- Una sola solicitud pendiente por persona y empresa
CREATE UNIQUE INDEX ux_join_requests_pending ON join_requests (company_id, user_id) WHERE status = 'PENDING';
CREATE INDEX ix_join_requests_company_status ON join_requests (company_id, status);
