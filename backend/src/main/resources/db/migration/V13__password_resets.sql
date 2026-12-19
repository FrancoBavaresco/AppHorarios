-- Enlaces de un solo uso para elegir una contraseña nueva (los emite el soporte de la plataforma; solo se guarda el SHA-256)
create table password_resets (
    id          bigserial primary key,
    user_id     bigint      not null references users (id),
    token_hash  varchar(64) not null unique,
    expires_at  timestamptz not null,
    used_at     timestamptz,
    revoked_at  timestamptz,
    created_by  bigint references users (id),
    created_at  timestamptz not null default now()
);
create index idx_password_resets_user on password_resets (user_id);
