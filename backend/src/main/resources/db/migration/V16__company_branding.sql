-- Apariencia de cada empresa (la cambia el dueño): colores para modo claro y oscuro y un logo para el encabezado.
-- Colores en hex #rrggbb; NULL = el color de la app. El logo se guarda acá (PNG, JPEG o WebP, hasta 512 KB).
create table company_branding (
    company_id            bigint primary key references companies (id),
    brand_color           varchar(7),
    brand_color_dark      varchar(7),
    header_color          varchar(7),
    header_color_dark     varchar(7),
    background_color      varchar(7),
    background_color_dark varchar(7),
    logo                  bytea,
    logo_type             varchar(20),
    logo_version          int         not null default 0,
    updated_at            timestamptz not null default now()
);
