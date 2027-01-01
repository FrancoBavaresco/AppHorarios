-- Versión de cada pedido: dos respuestas simultáneas no se pueden guardar las dos (la segunda recibe 409)
alter table vacation_requests add column version bigint not null default 0;
alter table absences          add column version bigint not null default 0;
alter table shift_swaps       add column version bigint not null default 0;
alter table overtime_entries  add column version bigint not null default 0;
alter table join_requests     add column version bigint not null default 0;

-- Última copia de seguridad (una sola fila, la escribe deploy/backup.sh) para mostrarla en el panel de soporte
create table backup_status (
    id            integer primary key default 1 check (id = 1),
    last_ok_at    timestamptz,
    last_ok_bytes bigint,
    last_error_at timestamptz
);
insert into backup_status (id) values (1);
