-- =====================================================================
-- Shift Manager — esquema inicial (SRS v1.0, sección 4)
-- Aislamiento multiempresa: toda entidad de empresa lleva company_id.
-- =====================================================================

-- ---------- Identidad ----------
CREATE TABLE users (
    id              BIGSERIAL PRIMARY KEY,
    email           VARCHAR(254) NOT NULL,
    password_hash   VARCHAR(100) NOT NULL,
    first_name      VARCHAR(100) NOT NULL,
    last_name       VARCHAR(100) NOT NULL,
    active          BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX ux_users_email ON users (lower(email));

-- ---------- Empresas ----------
CREATE TABLE companies (
    id              BIGSERIAL PRIMARY KEY,
    name            VARCHAR(150) NOT NULL,
    legal_name      VARCHAR(200),
    time_zone       VARCHAR(64)  NOT NULL DEFAULT 'America/Argentina/Buenos_Aires',
    contact_email   VARCHAR(254),
    phone           VARCHAR(40),
    address         VARCHAR(255),
    -- Configuración propia de cada empresa (p.ej. reglas de cancelación de intercambios)
    settings        JSONB        NOT NULL DEFAULT '{}'::jsonb,
    active          BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE memberships (
    id              BIGSERIAL PRIMARY KEY,
    company_id      BIGINT       NOT NULL REFERENCES companies (id),
    user_id         BIGINT       NOT NULL REFERENCES users (id),
    role            VARCHAR(20)  NOT NULL CHECK (role IN ('MANAGER', 'EMPLOYEE')),
    active          BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ux_memberships_company_user UNIQUE (company_id, user_id)
);
CREATE INDEX ix_memberships_user ON memberships (user_id);

CREATE TABLE employee_profiles (
    id              BIGSERIAL PRIMARY KEY,
    membership_id   BIGINT       NOT NULL UNIQUE REFERENCES memberships (id),
    company_id      BIGINT       NOT NULL REFERENCES companies (id),
    employee_code   VARCHAR(40),
    position        VARCHAR(100),
    phone           VARCHAR(40),
    hire_date       DATE,
    weekly_hours    NUMERIC(5, 2),
    notes           TEXT,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX ix_employee_profiles_company ON employee_profiles (company_id);

-- ---------- Planificación ----------
CREATE TABLE shift_types (
    id              BIGSERIAL PRIMARY KEY,
    company_id      BIGINT       NOT NULL REFERENCES companies (id),
    name            VARCHAR(60)  NOT NULL,
    color           VARCHAR(9)   NOT NULL DEFAULT '#3b82f6',
    default_start   TIME,
    default_end     TIME,
    is_day_off      BOOLEAN      NOT NULL DEFAULT FALSE,   -- tipo "Franco"
    active          BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ux_shift_types_company_name UNIQUE (company_id, name)
);

CREATE TABLE schedules (
    id              BIGSERIAL PRIMARY KEY,
    company_id      BIGINT       NOT NULL REFERENCES companies (id),
    year            SMALLINT     NOT NULL,
    month           SMALLINT     NOT NULL CHECK (month BETWEEN 1 AND 12),
    status          VARCHAR(20)  NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT', 'PUBLISHED')),
    current_version INT          NOT NULL DEFAULT 0,
    published_at    TIMESTAMPTZ,
    created_by      BIGINT       REFERENCES users (id),
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ux_schedules_company_period UNIQUE (company_id, year, month)
);

-- Instantánea inmutable de cada publicación (historial de versiones)
CREATE TABLE schedule_versions (
    id              BIGSERIAL PRIMARY KEY,
    schedule_id     BIGINT       NOT NULL REFERENCES schedules (id),
    company_id      BIGINT       NOT NULL REFERENCES companies (id),
    version_number  INT          NOT NULL,
    snapshot        JSONB        NOT NULL,
    change_summary  TEXT,
    published_by    BIGINT       NOT NULL REFERENCES users (id),
    published_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ux_schedule_versions UNIQUE (schedule_id, version_number)
);

CREATE TABLE shifts (
    id              BIGSERIAL PRIMARY KEY,
    company_id      BIGINT       NOT NULL REFERENCES companies (id),
    schedule_id     BIGINT       NOT NULL REFERENCES schedules (id),
    membership_id   BIGINT       NOT NULL REFERENCES memberships (id),
    shift_type_id   BIGINT       REFERENCES shift_types (id),
    work_date       DATE         NOT NULL,              -- día de planificación
    starts_at       TIMESTAMPTZ,                        -- NULL en francos
    ends_at         TIMESTAMPTZ,
    is_day_off      BOOLEAN      NOT NULL DEFAULT FALSE,
    status          VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE'
                    CHECK (status IN ('ACTIVE', 'MODIFIED', 'SWAPPED', 'CANCELLED')),
    notes           VARCHAR(500),
    version         INT          NOT NULL DEFAULT 0,    -- bloqueo optimista
    created_by      BIGINT       REFERENCES users (id),
    updated_by      BIGINT       REFERENCES users (id),
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ck_shift_times CHECK (
        (is_day_off AND starts_at IS NULL AND ends_at IS NULL)
        OR (NOT is_day_off AND starts_at IS NOT NULL AND ends_at IS NOT NULL AND ends_at > starts_at)
    )
);
CREATE INDEX ix_shifts_company_date ON shifts (company_id, work_date);
CREATE INDEX ix_shifts_schedule ON shifts (schedule_id);
CREATE INDEX ix_shifts_member_date ON shifts (membership_id, work_date);

-- ---------- Intercambios ----------
CREATE TABLE shift_swaps (
    id                     BIGSERIAL PRIMARY KEY,
    company_id             BIGINT      NOT NULL REFERENCES companies (id),
    requester_membership_id BIGINT     NOT NULL REFERENCES memberships (id),
    target_membership_id   BIGINT      NOT NULL REFERENCES memberships (id),
    requester_shift_id     BIGINT      NOT NULL REFERENCES shifts (id),
    target_shift_id        BIGINT      NOT NULL REFERENCES shifts (id),
    status                 VARCHAR(30) NOT NULL DEFAULT 'PENDING_PEER'
                           CHECK (status IN ('PENDING_PEER', 'PEER_REJECTED', 'PENDING_MANAGER',
                                             'APPROVED', 'MANAGER_REJECTED', 'CANCELLED', 'INVALIDATED')),
    message                VARCHAR(500),
    peer_responded_at      TIMESTAMPTZ,
    manager_id             BIGINT      REFERENCES users (id),
    manager_responded_at   TIMESTAMPTZ,
    manager_comment        VARCHAR(500),
    created_at             TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at             TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_swap_distinct CHECK (requester_shift_id <> target_shift_id)
);
CREATE INDEX ix_swaps_company_status ON shift_swaps (company_id, status);

-- ---------- Horas extras ----------
CREATE TABLE overtime_entries (
    id              BIGSERIAL PRIMARY KEY,
    company_id      BIGINT       NOT NULL REFERENCES companies (id),
    membership_id   BIGINT       NOT NULL REFERENCES memberships (id),
    work_date       DATE         NOT NULL,
    starts_at       TIMESTAMPTZ  NOT NULL,
    ends_at         TIMESTAMPTZ  NOT NULL,
    reason          VARCHAR(500),
    status          VARCHAR(20)  NOT NULL DEFAULT 'PENDING'
                    CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'CANCELLED')),
    source          VARCHAR(20)  NOT NULL DEFAULT 'EMPLOYEE_REQUEST'
                    CHECK (source IN ('EMPLOYEE_REQUEST', 'MANAGER_ENTRY')),
    reviewed_by     BIGINT       REFERENCES users (id),
    reviewed_at     TIMESTAMPTZ,
    review_comment  VARCHAR(500),
    created_by      BIGINT       NOT NULL REFERENCES users (id),
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ck_overtime_times CHECK (ends_at > starts_at)
);
CREATE INDEX ix_overtime_company_date ON overtime_entries (company_id, work_date);

-- Horas trabajadas declaradas/registradas manualmente (RF-08: no es comprobación de asistencia)
CREATE TABLE work_records (
    id              BIGSERIAL PRIMARY KEY,
    company_id      BIGINT       NOT NULL REFERENCES companies (id),
    membership_id   BIGINT       NOT NULL REFERENCES memberships (id),
    shift_id        BIGINT       REFERENCES shifts (id),
    work_date       DATE         NOT NULL,
    starts_at       TIMESTAMPTZ  NOT NULL,
    ends_at         TIMESTAMPTZ  NOT NULL,
    source          VARCHAR(20)  NOT NULL DEFAULT 'MANUAL' CHECK (source IN ('MANUAL', 'IMPORT')),
    recorded_by     BIGINT       NOT NULL REFERENCES users (id),
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ck_work_record_times CHECK (ends_at > starts_at)
);
CREATE INDEX ix_work_records_company_date ON work_records (company_id, work_date);

-- ---------- Notificaciones ----------
CREATE TABLE notifications (
    id              BIGSERIAL PRIMARY KEY,
    company_id      BIGINT       NOT NULL REFERENCES companies (id),
    user_id         BIGINT       NOT NULL REFERENCES users (id),
    type            VARCHAR(50)  NOT NULL,
    title           VARCHAR(200) NOT NULL,
    body            VARCHAR(1000),
    entity_type     VARCHAR(50),
    entity_id       BIGINT,
    read_at         TIMESTAMPTZ,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX ix_notifications_user_unread ON notifications (user_id, company_id) WHERE read_at IS NULL;

-- ---------- Auditoría ----------
CREATE TABLE audit_logs (
    id              BIGSERIAL PRIMARY KEY,
    company_id      BIGINT       REFERENCES companies (id),
    actor_user_id   BIGINT       REFERENCES users (id),
    action          VARCHAR(60)  NOT NULL,
    entity_type     VARCHAR(50)  NOT NULL,
    entity_id       BIGINT,
    details         JSONB,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX ix_audit_company_created ON audit_logs (company_id, created_at DESC);
CREATE INDEX ix_audit_entity ON audit_logs (entity_type, entity_id);
