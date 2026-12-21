-- Feriados nacionales: se bajan de un servicio público con el calendario oficial y se renuevan cada semana.
-- Solo se usan para resaltar días en los calendarios (no cambian reglas ni alertas).
create table holidays (
    country    char(2)      not null,
    day        date         not null,
    name       varchar(300) not null,
    kind       varchar(30),
    primary key (country, day)
);

-- Cuándo se bajó por última vez cada año (para renovarlo una vez por semana).
create table holiday_years (
    country    char(2)     not null,
    year       int         not null,
    fetched_at timestamptz not null,
    primary key (country, year)
);
