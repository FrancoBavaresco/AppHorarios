-- Faltas y licencias: el empleado avisa que no va (REPORTED) y el encargado lo confirma, o el encargado la registra directamente.
-- Una ausencia confirmada bloquea la asignación de turnos en esos días; no ocupa el cupo de vacaciones.
create table absences (
    id             bigserial primary key,
    company_id     bigint      not null references companies (id),
    membership_id  bigint      not null references memberships (id),
    branch_id      bigint      references branches (id),            -- sucursal base al empezar
    kind           varchar(20) not null check (kind in ('SICK', 'FAMILY', 'STUDY', 'PERSONAL', 'LEAVE', 'NO_SHOW')),
    starts_on      date        not null,
    ends_on        date        not null,
    status         varchar(20) not null check (status in ('REPORTED', 'CONFIRMED', 'REJECTED', 'CANCELLED')),
    note           varchar(500),
    review_comment varchar(500),
    created_by     bigint      not null references users (id),
    reviewed_by    bigint      references users (id),
    reviewed_at    timestamptz,
    created_at     timestamptz not null default now(),
    updated_at     timestamptz not null default now(),
    check (ends_on >= starts_on)
);
create index idx_absences_member on absences (membership_id, starts_on);
create index idx_absences_company on absences (company_id, starts_on);
