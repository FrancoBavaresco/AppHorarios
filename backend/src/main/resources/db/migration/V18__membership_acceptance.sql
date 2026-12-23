-- Pertenecer a una empresa exige aceptar su invitación (con el enlace y la contraseña de la cuenta), aunque la persona
-- ya tenga cuenta: nadie verificó que quien creó esa cuenta sea el dueño del correo. NULL = invitación sin aceptar.
alter table memberships add column accepted_at timestamptz;
update memberships m set accepted_at = m.created_at
from users u where u.id = m.user_id and (u.password_hash is not null or u.google_subject is not null);

-- Las sesiones emitidas antes de este momento dejan de valer (se marca al restablecer la contraseña).
alter table users add column sessions_valid_from timestamptz;

-- Claves de soporte entregadas pero nunca confirmadas: se generan de nuevo, ahora con código de activación.
update platform_admins set totp_secret = null where enrolled_at is null;
