-- Tipo de empleado: comun, franquero, refuerzo o vendedor a prueba (los tres ultimos rotan entre sucursales).
-- is_floater se conserva sincronizado (FLOATER) para no romper consultas existentes.
alter table employee_profiles add column staff_type varchar(20) not null default 'REGULAR';
update employee_profiles set staff_type = 'FLOATER' where is_floater;
alter table employee_profiles add constraint employee_profiles_staff_type_chk
    check (staff_type in ('REGULAR', 'FLOATER', 'REINFORCEMENT', 'TRIAL'));
