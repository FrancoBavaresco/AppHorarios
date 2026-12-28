-- Cuántas personas tienen que estar a la vez en la sucursal. 2 = lo que se avisaba hasta ahora (nadie solo);
-- 1 = está bien que haya una sola persona, no se avisa.
alter table branches add column min_staff int not null default 2 check (min_staff between 1 and 50);
