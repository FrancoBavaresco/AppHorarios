-- Temporadas y días festivos de la empresa (se crean en «Plantillas»): fechas que se repiten cada año con su horario.
create table special_hours (
    id         bigserial primary key,
    company_id bigint      not null references companies (id),
    name       varchar(60) not null,
    kind       varchar(20) not null check (kind in ('SEASON', 'HOLIDAY')),
    dates      jsonb       not null,                -- [{"from": "12-24", "to": "12-24"}, ...]
    week       jsonb       not null,                -- lunes a domingo, null = cerrado
    branch_ids jsonb,                               -- NULL = todas las sucursales, también las que se creen después
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);
create unique index uq_special_hours_name on special_hours (company_id, lower(name));

-- Las que rigen en cada sucursal, ya resueltas (las mantiene SpecialHoursService).
alter table branches add column special_seasons jsonb not null default '[]';
