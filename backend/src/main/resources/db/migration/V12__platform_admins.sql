-- Administradores de la plataforma (soporte técnico). Quién puede serlo lo decide la configuración del servidor
-- (PLATFORM_ADMIN_EMAILS); esta tabla guarda su segundo factor (TOTP) y el último código usado.
create table platform_admins (
    user_id      bigint primary key references users (id),
    totp_secret  varchar(64),
    enrolled_at  timestamptz,
    last_step    bigint      not null default 0,
    enabled      boolean     not null default true,
    created_at   timestamptz not null default now()
);
