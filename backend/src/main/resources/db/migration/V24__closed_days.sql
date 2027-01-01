-- Días en que la sucursal no abre (CLOSED) y fechas de una sola vez: year = solo ese año, NULL = todos los años.
alter table special_hours drop constraint special_hours_kind_check;
alter table special_hours add constraint special_hours_kind_check check (kind in ('SEASON', 'HOLIDAY', 'CLOSED'));
alter table special_hours add column year int check (year between 2000 and 2100);
