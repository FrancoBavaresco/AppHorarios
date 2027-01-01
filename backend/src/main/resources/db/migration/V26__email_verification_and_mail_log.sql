-- Correo confirmado: con un enlace que llegó a esa casilla o con Google. Las cuentas que ya existían se dan por confirmadas.
alter table users add column email_verified_at timestamptz;
alter table users add column email_token_hash text unique;
alter table users add column email_token_sent_at timestamptz;
update users set email_verified_at = now() where password_hash is not null or google_subject is not null;

-- Enlace distinto del que ve quien invita: aceptar con este prueba que el correo es de la persona
alter table invitations add column mail_token_hash text unique;

-- Correos mandados a direcciones sin confirmar, para los topes diarios (sin la dirección, solo su hash; se borra a los 2 días)
create table mail_log (
    id             bigint generated always as identity primary key,
    kind           text not null,
    company_id     bigint,
    recipient_hash text not null,
    created_at     timestamptz not null default now()
);
create index idx_mail_log_recent on mail_log (kind, created_at);
