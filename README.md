# Shift Manager — Gestión de Horarios Laborales

Aplicación web SaaS multiempresa para planificar horarios mensuales, consultar turnos, gestionar intercambios entre empleados y registrar horas extras.

## Puesta en marcha (desarrollo)

Requisitos: Java 21, Node 20+, Docker.

```bash
docker compose up -d db
cd backend && ./mvnw spring-boot:run          # http://localhost:8080  (Swagger: /swagger-ui.html)
cd frontend && npm install && npm run dev     # http://localhost:5173
```

Variables de entorno del backend (con valores por defecto para desarrollo):

| Variable | Defecto | Uso |
|---|---|---|
| `DB_URL` | `jdbc:postgresql://localhost:5432/shiftmanager` | Conexión |
| `DB_USER` / `DB_PASSWORD` | `shiftmanager` | Credenciales |
| `JWT_SECRET` | secreto de desarrollo | **Obligatorio cambiar en producción** (≥ 32 bytes) |
| `JWT_TTL_MINUTES` | `480` | Vigencia del token |
| `CORS_ORIGINS` | `http://localhost:5173` | Orígenes permitidos |
| `FRONTEND_URL` | `http://localhost:5173` | Base de los enlaces de invitación |
| `INVITATION_TTL_DAYS` | `7` | Vigencia de las invitaciones |

## API (Fase 1)

| Método | Ruta | Rol | Descripción |
|---|---|---|---|
| POST | `/api/auth/register` | público | Crea empresa + encargado y devuelve token |
| POST | `/api/auth/login` | público | Login; token con la empresa activa |
| POST | `/api/auth/switch-company/{companyId}` | autenticado | Reemite token para otra empresa del usuario |
| GET | `/api/me` | autenticado | Usuario, empresa activa, rol y empresas disponibles |
| GET | `/api/company` | autenticado | Datos de la empresa activa |
| PUT | `/api/company` | MANAGER | Actualiza nombre, razón social, zona horaria |
| GET | `/api/memberships` | MANAGER | Miembros de la empresa activa |

## API (Fase 2 — empleados)

| Método | Ruta | Rol | Descripción |
|---|---|---|---|
| GET | `/api/employees?includeInactive=` | MANAGER | Plantel con datos laborales y estado (ACTIVE / INVITED / INACTIVE) |
| GET | `/api/employees/{id}` | MANAGER | Ficha del empleado |
| POST | `/api/employees` | MANAGER | Alta; devuelve un enlace de invitación (una sola vez), también si la persona ya tiene cuenta |
| PUT | `/api/employees/{id}` | MANAGER | Edita nombre, rol y datos laborales |
| POST | `/api/employees/{id}/deactivate`, `/activate` | MANAGER | Baja / reactivación (no hay borrado físico) |
| POST | `/api/employees/{id}/invitation` | MANAGER | Genera un enlace nuevo e invalida el anterior |
| GET | `/api/employees/{id}/history` | MANAGER | Historial de cambios (auditoría) |
| GET | `/api/invitations/{token}` | público | Datos de la invitación |
| POST | `/api/invitations/{token}/accept` | público | Crea la contraseña (o verifica la de la cuenta que ya existe) y abre sesión |

Las invitaciones todavía no se envían por correo: el encargado copia el enlace y lo comparte. Vencen a los `INVITATION_TTL_DAYS` días (7 por defecto) y el token se guarda solo como hash SHA-256.

## API (Fase 3 — calendarios)

| Método | Ruta | Rol | Descripción |
|---|---|---|---|
| GET | `/api/shift-types` | autenticado | Tipos de turno de la empresa |
| POST / PUT | `/api/shift-types`, `/api/shift-types/{id}` | MANAGER | Alta / edición / desactivación (`active`) |
| GET | `/api/schedules` | autenticado | Calendarios (los empleados solo ven los publicados) |
| POST | `/api/schedules` | MANAGER | Crea un mes en borrador; `copyPreviousMonth` duplica el anterior por día de la semana |
| GET | `/api/schedules/{id}` | autenticado | Turnos, empleados y tipos del mes |
| POST / PUT / DELETE | `/api/schedules/{id}/shifts[/{shiftId}]` | MANAGER | Asignar, modificar y quitar turnos |
| POST | `/api/schedules/{id}/copy` | MANAGER | Copia un rango de días (día o semana) a otra fecha |
| POST | `/api/schedules/{id}/publish` | MANAGER | Publica una nueva versión y notifica al personal |
| GET | `/api/schedules/{id}/issues` | MANAGER | Alertas de planificación |
| GET | `/api/schedules/{id}/versions[/{n}]` | MANAGER | Versiones publicadas e instantánea de cada una |
| GET | `/api/schedules/{id}/changes` | MANAGER | Historial: creación, publicaciones y cambios posteriores |
| GET | `/api/notifications`, `/unread-count` | autenticado | Notificaciones del usuario |
| POST | `/api/notifications/{id}/read`, `/read-all` | autenticado | Marcar como leídas |

Reglas de planificación:
- Horas en la zona horaria de la empresa; si la salida es anterior o igual a la entrada, el turno termina al día siguiente.
- Se bloquean superposiciones, francos en días con turno (y al revés) y fechas fuera del mes.
- Alertas (no bloquean): descanso menor a 12 h, más de 6 días seguidos, horas semanales por encima de las pactadas, días sin cobertura y empleados dados de baja con turnos.
- En borrador los cambios son libres. Después de publicar, cada cambio queda auditado, el turno pasa a `MODIFIED` (o `CANCELLED` si se quita, sin borrado físico) y se notifica al empleado.

## API — Sucursales

| Método | Ruta | Rol | Descripción |
|---|---|---|---|
| GET | `/api/branches`, `/api/branches/{id}` | autenticado | Sucursales con su cantidad de empleados |
| POST / PUT | `/api/branches`, `/api/branches/{id}` | MANAGER | Alta y edición (nombre, dirección) |
| POST | `/api/branches/{id}/deactivate`, `/activate` | MANAGER | Sin borrado físico; no se desactiva con personal asignado ni la última activa |
| POST | `/api/employees/{id}/transfer` | MANAGER | Traslado (rotación) a otra sucursal desde una fecha |
| GET | `/api/employees/{id}/branches` | MANAGER | Historial de sucursales del empleado |
| GET | `/api/schedules?branchId=` | autenticado | Calendarios de una sucursal |
| GET | `/api/schedules/branch-history?branchId=` | MANAGER | Historial de la sucursal: traslados y cambios de sus calendarios |
| GET | `/api/schedules/{id}/stats` | MANAGER | Estadísticas de planificación del mes |
| GET | `/api/schedules/{id}/export` | autenticado | Excel (.xlsx) con la grilla y el detalle de turnos |

Reglas:
- Cada empresa arranca con una «Sucursal principal». Cada empleado tiene una sucursal base con historial (`branch_assignments`); el alta pide la sucursal.
- Un calendario es de una sucursal y un mes. Planifica al personal con base en la sucursal durante el mes, a los **franqueros** (marca en la ficha) y a quien ya tenga turnos ahí.
- Las superposiciones y francos se validan por persona en todas las sucursales; la grilla muestra los turnos que la persona tiene en otras.
- Copiar desde otra sucursal (`sourceBranchId` en `/copy`) crea **turnos vacantes** (sin empleado) para asignar; los francos no se copian. Las vacantes generan la alerta `VACANT_SHIFT`.
- Al publicar se notifica al personal de la sucursal y a quien tenga turnos en ese calendario.

## API (Fase 4 — empleados e intercambios)

| Método | Ruta | Rol | Descripción |
|---|---|---|---|
| GET | `/api/calendar?from&to[&branchId][&membershipId][&mine]` | autenticado | Turnos propios y de compañeros (máx. 62 días). Los empleados ven solo calendarios publicados y no ven observaciones ajenas |
| GET | `/api/swaps/mine` | autenticado | Solicitudes enviadas y recibidas |
| GET | `/api/swaps[?pending=true]` | MANAGER | Todas las solicitudes de la empresa / pendientes de aprobación |
| POST | `/api/swaps` | autenticado | Pedir un intercambio (`requesterShiftId`, `targetShiftId`, `message`) |
| POST | `/api/swaps/{id}/accept`, `/reject` | compañero | Respuesta del compañero |
| POST | `/api/swaps/{id}/cancel` | solicitante | Cancelar mientras esté pendiente |
| POST | `/api/swaps/{id}/approve`, `/decline` | MANAGER | Decisión final (`comment` opcional) |

Reglas:
- Flujo: `PENDING_PEER` → `PENDING_MANAGER` → `APPROVED` (o `PEER_REJECTED` / `MANAGER_REJECTED` / `CANCELLED` / `INVALIDATED`). Cada paso notifica y queda auditado (`ShiftSwap`); al aprobar, ambos turnos pasan a `SWAPPED` y el cambio aparece en el historial del calendario (`SHIFT_SWAPPED`).
- Solo se intercambian turnos publicados, futuros, activos (ni modificados ni ya intercambiados) y de personas activas; no dos francos.
- Se revalida al aceptar y al aprobar: si el intercambio dejaría superposiciones o un franco con turno, o si un turno cambió, la solicitud queda `INVALIDATED`. Al aprobar uno se invalidan las demás solicitudes abiertas sobre esos turnos, y modificar o quitar un turno publicado invalida las suyas.

## API (Fase 5 — horas y estadísticas)

| Método | Ruta | Rol | Descripción |
|---|---|---|---|
| GET | `/api/overtime/mine` | autenticado | Horas extras propias |
| GET | `/api/overtime?status&membershipId&branchId&from&to` | MANAGER | Búsqueda de horas extras |
| POST | `/api/overtime` | autenticado | Pedir horas extras (`workDate`, `startTime`, `endTime`, `reason`) |
| POST | `/api/overtime/entries` | MANAGER | Cargar horas extras de un empleado (quedan aprobadas) |
| POST | `/api/overtime/{id}/approve`, `/reject` | MANAGER | Resolver un pedido (`comment` opcional) |
| POST | `/api/overtime/{id}/cancel` | dueño / MANAGER | Cancelar un pedido pendiente; el encargado también anula aprobadas |
| GET | `/api/work-records?from&to&branchId&membershipId` | MANAGER | Planilla: turnos publicados ya ocurridos con su registro, más horas sueltas |
| GET | `/api/work-records/mine?from&to` | autenticado | Planilla propia |
| POST | `/api/work-records` | MANAGER | Registrar un turno (`shiftId`, horas opcionales) u horas sueltas (`membershipId`, `workDate`) |
| POST | `/api/work-records/confirm` | MANAGER | Confirmar turnos según lo programado (`shiftIds`) |
| PUT / DELETE | `/api/work-records/{id}` | MANAGER | Corregir o quitar un registro (auditado) |
| GET | `/api/statistics/me?year&month` | autenticado | Estadísticas propias |
| GET | `/api/statistics/employees/{id}?year&month` | MANAGER | Estadísticas de un empleado |
| GET | `/api/statistics/company?year&month&branchId` | MANAGER | Totales, comparación entre empleados, distribución, sucursales y tendencia de 6 meses |
| GET | `/api/statistics/company/export?year&month&branchId` | MANAGER | Informe mensual en Excel |

Reglas:
- **Programadas ≠ registradas.** Programadas: turnos de calendarios publicados. Registradas: fichadas, importadas o cargadas a mano por el encargado. La diferencia compara lo registrado con lo programado **hasta hoy**.
- Horas extras: hasta 3 meses atrás y 1 mes adelante, máximo 16 h, sin superponerse con turnos ni con otras horas extras; solo las aprobadas cuentan. Cada paso notifica y se audita (`Overtime`).
- Un registro por turno; solo turnos de trabajo publicados, asignados y ya ocurridos. Las correcciones y bajas quedan en la auditoría (`WorkRecord`).
- Las horas extras y los registros guardan la sucursal (la del turno o la base de ese día) para filtrar por sucursal.

## API (Fase 6 — fichajes)

| Método | Ruta | Rol | Descripción |
|---|---|---|---|
| GET | `/api/clock` | autenticado | Estado propio: entrada abierta (si la hay) y turno que corresponde ahora |
| POST | `/api/clock/in`, `/api/clock/out` | autenticado | Fichar entrada / salida |
| POST | `/api/work-records/import` | MANAGER | Importar un CSV de fichajes (`content`): `email, fecha, entrada, salida[, nota]`; devuelve creados, asociados a turno y filas omitidas |

Reglas:
- Los fichajes son registros de horas (`work_records`) con origen `CLOCK` o `IMPORT` (`MANUAL` = carga del encargado). Una entrada sin salida queda abierta (`ends_at` NULL, 0 h) y hay a lo sumo una por persona.
- La entrada se asocia al turno publicado propio que abarca ese momento (desde 2 h antes de que empiece hasta que termina) y que todavía no tiene registro; si no hay, queda como horas sin turno. Marcas al minuto.
- La salida no puede pasar de 16 h desde la entrada: si alguien se olvidó de fichar, el encargado cierra el registro con «Cerrar» (PUT) y queda auditado.
- Importación: separador coma o punto y coma, fecha `AAAA-MM-DD` o `DD/MM/AAAA`, horas `HH:MM[:SS]`; cada fila se asocia al turno publicado de esa persona ese día que se superpone con la franja. Las filas inválidas o superpuestas con horas ya registradas se informan y se omiten (reimportar no duplica).
- Planilla: cada turno trae `attendance` (`NO_RECORD`, `OPEN`, `ON_TIME`, `IRREGULAR`) con minutos de llegada tarde y salida anticipada; tolerancia de 5 min. Llegar antes o quedarse después no se marca (eso son horas extras).

## API (Fase 6 — reportes PDF)

| Método | Ruta | Rol | Descripción |
|---|---|---|---|
| GET | `/api/schedules/{id}/export?format=pdf` | autenticado | Calendario mensual imprimible (grilla empleados × días, vacantes, cobertura y leyenda) en A4 apaisado |
| GET | `/api/statistics/company/export?year&month&branchId&format=pdf` | MANAGER | Informe mensual: comparación por persona (incluye llegadas tarde y salidas anticipadas), tipos de turno y sucursales |
| GET | `/api/statistics/me/export?year&month` | autenticado | Informe de horas propio con detalle por día y espacio para firmas |
| GET | `/api/statistics/employees/{id}/export?year&month` | MANAGER | Informe de horas de una persona |

Sin `format` (o `format=xlsx`) las exportaciones siguen devolviendo Excel. Los PDF se arman con OpenPDF sobre los mismos datos que la pantalla (`ScheduleService.detail`, `StatisticsService`, planilla de `WorkRecordService`).

## API (Fase 6 — notificaciones por correo)

| Método | Ruta | Rol | Descripción |
|---|---|---|---|
| GET / PUT | `/api/notifications/preferences` | autenticado | `emailNotifications` (preferencia propia) y `mailEnabled` (si el servidor tiene SMTP) |

- Toda notificación de la app (`NotificationService.notify`) se copia por correo, al confirmarse la transacción, a quien tiene la preferencia activa, cuenta creada y membresía activa. Envío en segundo plano; un fallo de SMTP solo queda en el log.
- Invitaciones: además del enlace, se envían por correo (`invitation.emailed`).
- Recordatorio de turno (`SHIFT_REMINDER`): una vez por turno publicado, `REMINDER_LEAD_HOURS` (12) antes; si el turno cambia o se intercambia, se vuelve a avisar.
- Configuración por variables `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD`, `MAIL_FROM`: ver [deploy/CORREO.md](deploy/CORREO.md).

## API (link para sumarse e inicio de sesión con Google)

| Método | Ruta | Rol | Descripción |
|---|---|---|---|
| GET | `/api/auth/config` | público | `googleClientId` (null = Google apagado) |
| POST | `/api/auth/google` | público | Entrar con el ID token de Google (`credential`). La primera vez responde 428 con `passwordStep` (`CREATE`/`CONFIRM`) y se reintenta con `password` |
| POST | `/api/auth/register/google` | público | Registrar empresa con Google (`credential`, `companyName`, `timeZone`) |
| GET | `/api/join/{code}` | público | Empresa del link y si Google está activo |
| POST | `/api/join/{code}` · `/api/join/{code}/google` | público | Pedir unirse con correo y contraseña o con Google ⇒ `PENDING` (o `MEMBER` + token si ya pertenecía) |
| GET · PUT | `/api/join-link` | MANAGER | Link de la empresa (se crea la primera vez) · activarlo/desactivarlo |
| POST | `/api/join-link/regenerate` | MANAGER | Código nuevo: el link anterior deja de funcionar |
| GET | `/api/join-requests` | MANAGER | Pedidos pendientes |
| POST | `/api/join-requests/{id}/approve` · `/reject` | MANAGER | Aprobar (`role`, `branchId`; mismo alta que la manual) o rechazar |

- El alta manual con invitación sigue disponible: el encargado elige entre cargar a la persona o compartir el link.
- Un pedido avisa a los encargados (`JOIN_REQUESTED`); al aprobarlo, la persona recibe `JOIN_APPROVED`. Mientras está pendiente, el inicio de sesión responde 403 con ese motivo.
- Configurar Google: [deploy/GOOGLE.md](deploy/GOOGLE.md).

## Cargar horarios rápido

- **Horarios** (menú del encargado): plantillas con nombre propio, horario corrido o cortado y color; se pueden duplicar y desactivar.
- En la grilla: tocar una celda la selecciona y tocarla otra vez (o doble clic / Enter) la edita. Ctrl+C / Ctrl+X / Ctrl+V copian, cortan y pegan (una celda copiada se repite en toda la selección; un bloque se pega desde la esquina), Mayús + flechas o «Seleccionar varias» amplían la selección, 1–9 asignan la plantilla con ese número y Supr quita los turnos. En el celular, «Pegar al tocar» pega en cada celda que se toque.
- API: `POST /api/schedules/{id}/shifts/batch` con `items` (`{shift}` alta, `{shiftId, shift}` cambio, `{shiftId, delete: true}` baja); responde `applied`, `skipped` y `skippedReasons`.

## Horario cortado

- En el editor de turnos, la casilla **Horario cortado** muestra dos tramos con entrada y salida cada uno (p. ej. 09–13 y 17–21). En la API: `breakStart` (salida del 1.er tramo) y `breakEnd` (entrada del 2.º) en `ShiftRequest`/`ShiftResponse`; sin ellos el turno es corrido.
- Tipo de turno «Cortado» (09–13 / 17–21) para todas las empresas; los tipos aceptan `defaultBreakStart`/`defaultBreakEnd`.
- Las horas no cuentan la pausa. Cada tramo se ficha por separado (`segment` 1 y 2) y la planilla compara cada tramo con lo programado.

## Despliegue

Producción en un VPS con Docker Compose (Caddy con HTTPS automático, backend, PostgreSQL y copias de seguridad): ver [deploy/README.md](deploy/README.md) (MVP gratis en tu PC con Tailscale Funnel: [deploy/PC-LOCAL.md](deploy/PC-LOCAL.md); Oracle Cloud + DuckDNS: [deploy/ORACLE-CLOUD.md](deploy/ORACLE-CLOUD.md)).
CI en GitHub Actions: tests del backend y build del frontend en cada push; en `main` publica las imágenes en `ghcr.io`.

## Plan

Ver SRS v1.0 — Fases 1 a 6. Fases 1 a 5 completas (más sucursales); Fase 6 completa: despliegue, fichajes, reportes PDF y notificaciones por correo.
