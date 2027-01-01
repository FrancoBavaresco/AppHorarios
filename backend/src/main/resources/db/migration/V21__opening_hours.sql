-- Horario de apertura y cierre por sucursal: semana tipo + temporadas que se repiten cada año (ver OpeningPlan).
-- NULL = sin definir: los turnos no tienen límite de horario.
alter table branches add column opening_hours jsonb;

-- Horarios predefinidos de la empresa. Al usarlos se copian a la sucursal: cambiarlos o borrarlos no toca lo ya copiado.
create table opening_templates (
    id         bigserial primary key,
    company_id bigint      not null references companies (id),
    name       varchar(80) not null,
    plan       jsonb       not null,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);
create unique index uq_opening_templates_name on opening_templates (company_id, lower(name));
