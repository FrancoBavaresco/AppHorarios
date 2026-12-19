-- Rol Dueño de la empresa (OWNER): todo lo del encargado y además administra las cuentas de encargados.
alter table memberships drop constraint memberships_role_check;
alter table memberships add constraint memberships_role_check check (role in ('OWNER', 'MANAGER', 'EMPLOYEE'));
-- En cada empresa, el primer encargado (quien la registró) pasa a ser el dueño
update memberships m set role = 'OWNER'
where m.id in (select min(id) from memberships where role = 'MANAGER' group by company_id);
