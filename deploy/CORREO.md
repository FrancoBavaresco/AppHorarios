# Notificaciones por correo

La app manda por correo:

- **Invitaciones** a los empleados nuevos (además del enlace que ve el encargado).
- **Avisos**: calendario publicado, cambios de turno, intercambios y horas extras (los mismos de la campana).
- **Recordatorio de turno**: unas horas antes de que empiece (12 h por defecto, `REMINDER_LEAD_HOURS`; 0 lo apaga).

Cada persona puede apagar los avisos por correo desde la campana de notificaciones. Sin correo configurado,
todo sigue funcionando con las notificaciones dentro de la app.

**Confirmar el correo y topes.** Quien se registra con contraseña recibe un enlace para confirmar su correo (con Google ya
queda confirmado). Mientras el dueño no lo confirme, las invitaciones de su empresa no salen por correo: la app muestra el
enlace para compartirlo a mano. Los avisos solo van a correos confirmados. Además hay topes diarios (`MAIL_*` y
`REGISTER_MAX_PER_HOUR` en `.env.example`).

## 1. Conseguir un SMTP gratuito

**Opción A — Brevo (recomendada, sin tarjeta, 300 correos por día)**

1. Creá una cuenta en https://www.brevo.com (plan Free).
2. En *Senders, domains & dedicated IPs → Senders*, agregá y verificá el correo que va a figurar como remitente.
3. En *SMTP & API → SMTP*, generá una **clave SMTP**. Ahí también figura tu **login SMTP**.

```
MAIL_HOST=smtp-relay.brevo.com
MAIL_PORT=587
MAIL_USERNAME=<login SMTP de Brevo>
MAIL_PASSWORD=<clave SMTP>
MAIL_FROM=Shift Manager <el-correo-que-verificaste@ejemplo.com>
```

**Opción B — Gmail (para pruebas o equipos chicos, unos 500 por día)**

1. Activá la verificación en dos pasos en tu cuenta de Google.
2. Creá una **contraseña de aplicación** en https://myaccount.google.com/apppasswords.

```
MAIL_HOST=smtp.gmail.com
MAIL_PORT=587
MAIL_USERNAME=tu-cuenta@gmail.com
MAIL_PASSWORD=<contraseña de aplicación de 16 letras>
MAIL_FROM=Shift Manager <tu-cuenta@gmail.com>
```

## 2. Cargarlo y reiniciar

Completá esas líneas en `deploy/.env` (nunca en el repositorio) y volvé a levantar la app:

- En tu PC: `powershell -ExecutionPolicy Bypass -File deploy\iniciar-pc.ps1`
- En un servidor: `docker compose -f deploy/docker-compose.prod.yml up -d`

En el log del backend aparece `Correo activado vía smtp-…`. Para probar, invitá a alguien con tu propio correo
o activá la casilla de la campana y publicá un calendario.

## Problemas comunes

- **No llega nada:** mirá `docker compose -f deploy/docker-compose.prod.yml logs backend | findstr correo` (o `grep`):
  un «No se pudo enviar» muestra el motivo (usuario o clave incorrectos, remitente no verificado).
- **Llega a spam:** usá como remitente un correo verificado en el proveedor; con dominio propio, configurá SPF y DKIM
  siguiendo la guía de Brevo.
- Los enlaces de los correos usan `PUBLIC_URL` (o `https://DOMAIN`): revisá que sea la dirección pública correcta.
