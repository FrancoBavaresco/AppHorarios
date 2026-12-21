-- Vacaciones: el encargado o el dueño abre períodos (por sucursal o para todas) y el personal pide días dentro de ellos.
-- Un pedido pendiente o aprobado ocupa sus días: en una sucursal no puede haber más personas de vacaciones a la vez
-- que branches.max_on_vacation (por defecto 1). Entre sucursales distintas no hay límite.
alter table branches add column max_on_vacation int not null default 1 check (max_on_vacation between 1 and 50);

create table vacation_periods (
    id         bigserial primary key,
    company_id bigint       not null references companies (id),
    branch_id  bigint       references branches (id),          -- NULL = todas las sucursales
    name       varchar(100) not null,
    starts_on  date         not null,
    ends_on    date         not null,
    min_days   int          check (min_days >= 1),
    max_days   int          check (max_days >= 1),
    active     boolean      not null default true,
    created_at timestamptz  not null default now(),
    updated_at timestamptz  not null default now(),
    check (ends_on >= starts_on),
    check (min_days is null or max_days is null or min_days <= max_days)
);
create index idx_vacation_periods_company on vacation_periods (company_id, ends_on);

create table vacation_requests (
    id             bigserial primary key,
    company_id     bigint      not null references companies (id),
    membership_id  bigint      not null references memberships (id),
    branch_id      bigint      not null references branches (id),  -- sucursal base al empezar las vacaciones
    period_id      bigint      not null references vacation_periods (id),
    starts_on      date        not null,
    ends_on        date        not null,
    status         varchar(20) not null default 'PENDING' check (status in ('PENDING', 'APPROVED', 'REJECTED', 'CANCELLED')),
    note           varchar(500),
    review_comment varchar(500),
    reviewed_by    bigint      references users (id),
    reviewed_at    timestamptz,
    created_at     timestamptz not null default now(),
    updated_at     timestamptz not null default now(),
    check (ends_on >= starts_on)
);
create index idx_vacation_requests_branch on vacation_requests (branch_id, starts_on, ends_on) where status in ('PENDING', 'APPROVED');
create index idx_vacation_requests_member on vacation_requests (membership_id, starts_on);
