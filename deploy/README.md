# Despliegue en un VPS con Docker

Un solo servidor corre todo con Docker Compose:

| Servicio | Qué hace | Puertos |
|---|---|---|
| `web` | Caddy: HTTPS automático (Let's Encrypt), sirve la SPA y hace de proxy de `/api` | 80, 443 (únicos expuestos) |
| `backend` | Spring Boot (perfil `prod`) | interno 8080 |
| `db` | PostgreSQL 17 con volumen persistente | interno |
| `backup` | `pg_dump` periódico con rotación en `deploy/backups/` | — |

Actuator (`/actuator/health`) y Swagger quedan internos: Caddy solo publica `/api/*`.

**MVP gratis sin tarjeta, en tu PC:** Docker + Tailscale Funnel (dirección fija `.ts.net` con HTTPS) → [PC-LOCAL.md](PC-LOCAL.md).

**Opción gratuita paso a paso:** Oracle Cloud Always Free + subdominio de DuckDNS, con un script que prepara el servidor → [ORACLE-CLOUD.md](ORACLE-CLOUD.md).

> Correo (invitaciones, avisos y recordatorios de turno): ver [CORREO.md](CORREO.md).
> Entrar con Google: ver [GOOGLE.md](GOOGLE.md).

## Requisitos

- VPS Linux con Docker Engine y el plugin Compose (2 GB de RAM alcanzan para empezar).
- Un dominio con registro DNS **A/AAAA** apuntando a la IP del VPS.
- Puertos **80 y 443** abiertos en el firewall (80 lo usa Let's Encrypt para validar).

## Primera instalación

```bash
git clone https://github.com/FrancoBavaresco/AppHorarios.git
cd AppHorarios/deploy
cp .env.example .env
# Completar DOMAIN, ACME_EMAIL, POSTGRES_PASSWORD y JWT_SECRET:
#   openssl rand -hex 24   → POSTGRES_PASSWORD
#   openssl rand -hex 32   → JWT_SECRET
nano .env
docker compose -f docker-compose.prod.yml up -d --build
docker compose -f docker-compose.prod.yml ps        # todos "healthy" / "running"
```

Al abrir `https://<DOMAIN>` se registra la primera empresa y su encargado. Flyway crea el esquema en el primer arranque.

Si falta una variable obligatoria, `docker compose` se niega a arrancar y dice cuál. El backend tampoco arranca en `prod` sin `JWT_SECRET` (mínimo 32 caracteres).

## Actualizar a una versión nueva

Compilando en el servidor:

```bash
cd AppHorarios && git pull origin main
cd deploy && docker compose -f docker-compose.prod.yml up -d --build
```

O con las imágenes que publica CI en `ghcr.io` al integrar en `main` (definir `BACKEND_IMAGE`, `WEB_IMAGE` y `TAG` en `.env`; si el paquete es privado, antes `docker login ghcr.io`):

```bash
docker compose -f docker-compose.prod.yml pull backend web
docker compose -f docker-compose.prod.yml up -d --no-build
```

Las migraciones de base se aplican solas al arrancar el backend. Antes de actualizar, hacer una copia (ver abajo); `iniciar-pc.ps1` la hace solo.

## Copias de seguridad

El servicio `backup` guarda un `pg_dump` cada `BACKUP_INTERVAL_HOURS` horas en `deploy/backups/` y borra las de más de `BACKUP_KEEP_DAYS` días. Si una falla, reintenta cada `BACKUP_RETRY_MINUTES` (5). La fecha de la última buena se ve en el panel de soporte (`/admin`). Con `BACKUP_EXTRA_DIR` guarda además una segunda copia en esa carpeta: conviene que esté en otro disco. **Aun así, llevá copias fuera del servidor** (p. ej. con `rsync` o `rclone` desde un cron).

Copia manual en el momento:

```bash
docker compose -f docker-compose.prod.yml run --rm --no-deps backup una-vez
```

Restaurar una copia (reemplaza los datos actuales; frenar antes el backend):

```bash
docker compose -f docker-compose.prod.yml stop backend
docker compose -f docker-compose.prod.yml exec -T db \
  pg_restore --clean --if-exists -U shiftmanager -d shiftmanager < backups/<archivo>.dump
docker compose -f docker-compose.prod.yml start backend
```

## Operación

```bash
docker compose -f docker-compose.prod.yml logs -f backend     # logs
docker compose -f docker-compose.prod.yml restart backend     # reiniciar
docker compose -f docker-compose.prod.yml logs backup         # resultado de las copias
```

- El certificado HTTPS se renueva solo (queda en el volumen `caddy-data`).
- Cambiar `JWT_SECRET` cierra todas las sesiones.
- Probar el stack en una máquina local: `DOMAIN=localhost` (Caddy usa un certificado local; el navegador pedirá aceptarlo).
