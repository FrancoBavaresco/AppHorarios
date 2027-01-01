# MVP gratis en tu PC: Docker + Tailscale Funnel

Corre el mismo stack de producción (Caddy, backend, PostgreSQL y copias de seguridad) en tu PC con Windows y lo publica en internet con **Tailscale Funnel**:

- Dirección fija con HTTPS: `https://<nombre-de-tu-pc>.<tu-tailnet>.ts.net`.
- Sin tarjeta de crédito, sin dominio y sin abrir puertos en el router.
- La app está disponible **mientras la PC y Docker Desktop estén prendidos**.

Cuando compres servidor y dominio, seguí [README.md](README.md): los datos se pasan con una copia (`pg_dump` / `pg_restore`).

## 1. Instalar Tailscale (una sola vez)

1. Descargar e instalar Tailscale para Windows desde <https://tailscale.com/download/windows>.
2. Abrirlo desde la bandeja del sistema e **iniciar sesión** (con Google, Microsoft o GitHub). El plan personal es gratis y no pide tarjeta.
3. Opcional: en <https://login.tailscale.com/admin/machines> podés renombrar la PC; el nombre forma parte de la dirección pública.

## 2. Levantar y publicar

En PowerShell, desde la carpeta del repositorio (`D:\AppHorarios`):

```powershell
powershell -ExecutionPolicy Bypass -File deploy\iniciar-pc.ps1
```

El script ([iniciar-pc.ps1](iniciar-pc.ps1)):

1. Verifica que Docker Desktop y Tailscale estén funcionando.
2. Crea `deploy\.env` con contraseñas generadas al azar (si ya existe, las conserva) y lo configura en modo túnel con tu dirección `.ts.net`.
3. Compila y levanta los contenedores.
4. Activa Funnel. **La primera vez** Tailscale muestra un enlace para habilitar HTTPS y Funnel en tu cuenta: abrilo, aceptá, y volvé a ejecutar el script.

Al terminar muestra la dirección. Abrila y registrá la empresa.

## 3. Que siga funcionando después de reiniciar la PC

- **Docker Desktop → Settings → General → Start Docker Desktop when you sign in**: activarlo. Los contenedores vuelven solos al arrancar Docker.
- Tailscale arranca con Windows y recuerda la configuración de Funnel.
- Que la PC no se suspenda mientras quieras la app disponible (Configuración → Sistema → Inicio/apagado y suspensión).

## Operación

```powershell
docker compose -f deploy\docker-compose.prod.yml ps              # estado
docker compose -f deploy\docker-compose.prod.yml logs -f backend  # logs
docker compose -f deploy\docker-compose.prod.yml stop             # apagar la app (los datos quedan)
tailscale funnel status                                           # qué está publicado
tailscale funnel --https=443 off                                  # dejar de publicar
```

- **Actualizar** a una versión nueva: `git pull` y volver a ejecutar `deploy\iniciar-pc.ps1`.
- **Copias de seguridad**: quedan en `deploy\backups` (una por día y otra antes de cada actualización, 14 días) y una segunda en `ShiftManager-copias`, en tu carpeta de usuario; para cambiarla, `BACKUP_EXTRA_DIR` en `deploy\.env`. Copiá una de las dos a un disco externo o a la nube de vez en cuando: si se pierde la PC, se pierden las dos. Restaurar: ver [README.md](README.md#copias-de-seguridad).

## Cómo funciona

Funnel recibe el tráfico HTTPS en los servidores de Tailscale y lo manda cifrado a tu PC, a `http://localhost:80`, donde Caddy sirve la app. En `deploy\.env` eso se configura con `DOMAIN=:80` (Caddy sin certificado propio) y `PUBLIC_URL=https://...ts.net` (orígenes permitidos y enlaces de invitación). `PUBLISH_ON=127.0.0.1:` hace que solo esta PC llegue a ese puerto: desde la red local se entra por la dirección pública, igual que desde afuera.

## Problemas comunes

| Síntoma | Qué revisar |
|---|---|
| El script dice que Tailscale no tiene la sesión iniciada | Abrir Tailscale desde la bandeja e iniciar sesión |
| Funnel muestra un enlace y falla | Es la habilitación de la primera vez: abrir el enlace, aceptar y volver a ejecutar |
| `port is already allocated` al levantar `web` | Otro programa usa el puerto 80 (IIS, Skype viejo, otro servidor): cerrarlo |
| La dirección no carga | `docker compose -f deploy\docker-compose.prod.yml ps` (todo `healthy`) y `tailscale funnel status` |
| Error 403 al iniciar sesión | `PUBLIC_URL` en `deploy\.env` no coincide con la dirección que usás: volver a ejecutar el script |
