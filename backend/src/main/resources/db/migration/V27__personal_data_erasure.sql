-- La persona pidió que se borren sus datos en esta empresa / ya se borraron (quedan turnos y horas sin nombre)
alter table memberships add column erasure_requested_at timestamptz;
alter table memberships add column erased_at timestamptz;
