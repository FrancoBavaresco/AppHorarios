# CLAUDE.md — Shift Manager

SaaS multiempresa de gestión de horarios laborales. Fuente de verdad funcional: SRS v1.0 (ver README).

## Stack
- `backend/`: Java 21, Spring Boot 4, Spring Security (JWT HS256 vía oauth2-resource-server), Spring Data JPA, PostgreSQL, Flyway, springdoc (Swagger en `/swagger-ui.html`).
- `frontend/`: React + TypeScript + Vite + Tailwind. Paleta «Rojo intenso» en `src/index.css` (`@theme`): las clases `indigo-*` son el rojo de marca y `slate-*` los grises; cambiar colores ahí, no clase por clase. Modo oscuro: `html.dark` redefine esas variables en el mismo archivo (botón `ThemeToggle`, preferencia en `utils/theme.ts`, `sm.theme`); para fondos de tarjetas usar `bg-surface`, no `bg-white`. (shadcn/ui, FullCalendar y Recharts se incorporan en las fases que los necesitan.)
- `docker-compose.yml`: PostgreSQL local.

## Comandos
- DB: `docker compose up -d db`
- Backend: `cd backend && ./mvnw spring-boot:run` (puerto 8080)
- Tests backend: `cd backend && ./mvnw test` (usa Testcontainers: requiere Docker)
- Frontend: `cd frontend && npm install && npm run dev` (puerto 5173, proxy `/api` → 8080)

## Flujo de Git (repo: github.com/FrancoBavaresco/AppHorarios)
- `main` = producción. Solo recibe merges desde `dev` cuando el usuario lo aprueba.
- `dev` = integración. Toda rama de trabajo sale de `dev` y vuelve a `dev` con `git merge --no-ff`.
- Una rama por requisito: `feature/RF-XX-descripcion` (p. ej. `feature/RF-03-gestion-horarios`); correcciones en `fix/descripcion`.
- Toda modificación se commitea y se pushea (`git push -u origin <rama>`), luego se integra en `dev` y se pushea `dev`.
- Antes de integrar: `./mvnw test` en backend y `npm run build` en frontend deben pasar.
- Modificar lo existente antes que crear desde cero: reutilizar entidades, servicios, componentes (`components/ui.tsx`, `EmployeeForm`, etc.) y extender migraciones con una `V{n}` nueva.

## Reglas de arquitectura (no negociables)
- Monolito modular: un paquete por módulo (`auth`, `company`, `employee`, `scheduling`, `shiftswap`, `overtime`, `statistics`, `notification`, `audit`, `common`). Sin microservicios.
- **Multiempresa:** la empresa activa sale SIEMPRE de la identidad autenticada (`CurrentUser` vía `CurrentUserProvider`), nunca de un `company_id` enviado por el cliente. Toda consulta de datos de empresa filtra por `companyId`.
- La membresía se revalida en cada request (cuenta o membresía desactivada ⇒ 401/403 aunque el JWT siga vigente).
- Roles: `MANAGER` (encargado) y `EMPLOYEE`. Proteger endpoints de encargado con `@PreAuthorize("hasRole('MANAGER')")`.
- Cambios de esquema solo con migraciones Flyway nuevas (`V{n}__desc.sql`); nunca editar una migración ya aplicada.
- No borrar físicamente datos con historial (empleados, turnos publicados): desactivar / versionar.
- Operaciones importantes ⇒ `AuditService.record(...)`.
- Horarios: `timestamptz` para inicio/fin de turno (admite turnos nocturnos); `date` para el día de planificación; zona horaria por empresa.
- Validar en backend (Bean Validation) además del frontend. Errores como `ProblemDetail` (RFC 9457).

## Estado
- Fase 1 (fundamentos) implementada: registro de empresa + encargado, login, cambio de empresa, `/api/me`, datos de empresa, listado de membresías, auditoría.
- Fase 2 (administración) implementada: alta por invitación (enlace con token de un solo uso, guardado como SHA-256), edición de datos laborales y rol, baja/reactivación sin borrado físico, historial por empleado desde `audit_logs`, panel del encargado.
- Reglas de empleados: siempre queda al menos un encargado activo; nadie se da de baja ni cambia su propio rol; el nombre de un usuario que pertenece a varias empresas no lo edita un encargado.
- Fase 3 (calendarios) implementada: tipos de turno, calendario mensual en borrador, grilla empleados × días, copia de día/semana, duplicar mes anterior, publicación con versiones (`schedule_versions.snapshot`), historial (`audit_logs` con entityType `Schedule`), alertas de planificación y notificaciones in-app.
- Los encargados no tienen horario: `ShiftService.apply` rechaza turnos para un `MANAGER` (también al copiar) y no aparecen en la grilla ni en «Compañeros» salvo que ya tuvieran turnos. En el front no ven «Mi horario», fichaje, «Mis solicitudes» ni «Mis horas».
- Edición tipo planilla en el editor de calendarios (`components/schedule/gridEditing.ts`, `GridToolbar`): selección rectangular, copiar/pegar (portapapeles en `localStorage`, se puede pegar en otro mes o sucursal), plantillas con teclas 1–9 y borrar selección. Todo va por `POST /api/schedules/{id}/shifts/batch` (`ShiftService.batch`: mismas reglas que alta/cambio/baja, omite lo inválido, una notificación por persona). Las plantillas (tipos de turno) se administran en la pestaña «Horarios» (`/templates`).
- Freno de ingreso (`common/security/LoginThrottle`): login y `POST /join/{code}` cuentan contraseñas erróneas por correo (5 en 15 min ⇒ 429 con `Retry-After`, en memoria). El límite por IP viene apagado: en modo túnel todas las visitas comparten IP. Variables `LOGIN_MAX_FAILURES`, `LOGIN_MAX_FAILURES_PER_IP`, `LOGIN_LOCK_MINUTES`.
- Publicar un calendario sin cambios desde la última versión ⇒ 409 (no crea versión ni avisa). Las alertas `NO_COVERAGE` solo cuentan desde hoy. Selectores de zona horaria con `zoneOptions(actual)` (el navegador lista nombres canónicos).
- Alerta `ALONE` (`ScheduleIssuesService.alone`): franjas del calendario con una sola persona trabajando en la sucursal (barrido de entradas y salidas por tramo; la pausa de un cortado no cuenta, las vacantes tampoco, un relevo exacto no es compañía).
- Reglas de calendarios: cambios posteriores a la publicación ⇒ auditar + `MODIFIED`/`CANCELLED` + notificar (ver `ShiftService`); validar siempre con `ShiftService.apply`, no duplicar reglas.
- Config: Jackson 3 trata booleanos omitidos como `false` (`fail-on-null-for-primitives: false`); no usar `hibernate.jdbc.time_zone` (corre las columnas `TIME`).
- Sucursales implementadas (`branch` + `scheduling`): `branches`, `branch_assignments` (sucursal base con historial; vigente = `end_date` NULL), `employee_profiles.is_floater`, `schedules.branch_id` (único por sucursal y mes) y turnos vacantes (`shifts.membership_id` NULL). Estadísticas y exportación Excel (Apache POI) se arman desde `ScheduleService.detail`.
- Reglas de sucursales: validar superposiciones por persona en todas las sucursales; copiar desde otra sucursal ⇒ vacantes; no desactivar una sucursal con personal ni la última activa; traslados con `BranchService.transfer` (cierra la asignación vigente el día anterior).
- Inicio del empleado: primero la tarjeta «Hola, nombre» con su próximo turno publicado (o el de hoy en curso), día, horario y sucursal (`NextShiftHero` en `PersonalPanel`, busca 30 días); debajo, «Tus próximos turnos»: lista por día solo con turnos propios (14 días). «Mi horario» pinta cada día con `dayTone` (`MonthCalendar`): hoy resaltado, pasado apagado, con turno o libre (sin turno o franco). Un turno en otra sucursal que la propia (la de `people[me]` en `/api/calendar`) marca la celda en ámbar con `BranchTag`.
- Fase 4 (empleados) implementada: panel personal, «Mi horario» (mes/semana), «Compañeros» y «Intercambios». `CalendarService` (`/api/calendar`) es la vista de lectura para empleados: solo publicados, sin observaciones ajenas; `swappable` decide qué turnos se pueden ofrecer. «Compañeros» es una planilla (personas × días, mes o semana) de una sucursal: un empleado solo recibe su sucursal y las sucursales donde tiene turnos en el período (pedir otra ⇒ 403; nunca vacantes ni turnos de otras sucursales). El encargado ve todas.
- Reglas de intercambios (`shiftswap`): validar factibilidad con `ShiftRepository.overlapsExcluding`/`findOnDateExcluding`; revalidar al aceptar y aprobar (`noRollbackFor = ConflictException` para persistir la invalidación); `ShiftService` publica `ShiftChangedEvent` al tocar un turno publicado y `ShiftSwapService` invalida las solicitudes abiertas.
- Fase 5 implementada: `overtime` (pedido → aprobación, carga directa del encargado) y `statistics` (`WorkRecord` = horas registradas a mano, `StatisticsService` individual/empresa con tendencia de 6 meses, informe Excel). V5 agrega `branch_id` a `overtime_entries` y `work_records`. Gráficos con Recharts (carga diferida en `/statistics`), colores de serie fijos en `components/stats/charts.tsx`.
- Reglas de estadísticas: programadas = solo calendarios publicados; registradas y programadas se muestran siempre separadas; la diferencia es contra lo programado hasta hoy; las horas extras solo suman aprobadas. Franjas horarias con `common/time/LocalRange` (fin ≤ inicio ⇒ día siguiente).
- Sucursal de una persona para mostrar o filtrar: la asignación vigente en la fecha (`findByCompanyOn` / `BranchService.branchOn`), no la última, porque un traslado puede estar programado a futuro.
- Despliegue (Fase 6): `deploy/` (compose de producción, Caddyfile, backups, guía) y `.github/workflows/ci.yml`. Perfil `prod` en `application-prod.yml`: secretos sin valor por defecto, Swagger apagado, Actuator solo `health` (interno, Caddy publica solo `/api/*`). Modo túnel (PC + Tailscale Funnel): `DOMAIN=:80` y `PUBLIC_URL` (orígenes CORS y enlaces de invitación; por defecto `https://DOMAIN`). Configuración nueva ⇒ variable de entorno en `application*.yml`, `docker-compose.prod.yml` y `.env.example`.
- Fichajes (Fase 6) implementados sobre `work_records` (V6): `source` MANUAL/IMPORT/CLOCK, `ends_at` NULL = fichaje abierto (uno por persona). `ClockService` (`/api/clock`) asocia la entrada al turno publicado propio en curso (ventana de 2 h antes); `WorkRecordImportService` importa CSV. La planilla compara con lo programado (`attendance`, tolerancia 5 min). Un registro abierto suma 0 h: usar `WorkRecord.hours()`, y `overlaps` trata el abierto como sin fin.
- Reportes PDF (Fase 6) con OpenPDF (`com.lowagie.*`): base común en `common/pdf/PdfKit` (A4, encabezado, pie, tablas); `SchedulePdfService` y `StatisticsPdfService`. Se piden con `format=pdf` en las exportaciones existentes (Excel por defecto) y en `/api/statistics/{me|employees/{id}}/export`. Armarlos desde los mismos servicios que la pantalla, sin recalcular.
- Notificaciones por correo (Fase 6, V7): `NotificationService.notify` publica `EmailNotifier.NotificationsCreated` y `EmailNotifier` envía tras el commit (`Mailer`, hilo propio; desactivado sin `MAIL_HOST`). Preferencia en `users.email_notifications`. Invitaciones por correo vía evento `InvitationIssued`. Recordatorios en `ShiftReminderService` (`shifts.reminder_sent_at`, se reinicia en `Shift.assign`/`swapWith`); la tarea periódica se apaga en tests (`app.notifications.reminders-job=false`). No notificar por correo por fuera de `notify`.
- Link para sumarse y Google (V8): `companies.join_code`/`join_enabled`, `join_requests` (PENDING/APPROVED/REJECTED, una pendiente por persona y empresa), `users.google_subject`. `JoinService` aprueba reutilizando `EmployeeService.create`. `GoogleTokenVerifier` valida el ID token (JWKS de Google, `GOOGLE_CLIENT_ID`); en tests se reemplaza por un bean `@Primary`. Quien entra solo con Google no tiene contraseña: usar `User.hasAccount()` (no `hasPassword()`) para saber si dejó de ser invitado. Entrar con Google nunca crea empresas ni membresías.
- Fichar desde la app está en pausa (próxima versión): `ClockCard` se muestra deshabilitada («Próximamente») con `CLOCK_ENABLED = false`; el backend (`/api/clock`) sigue intacto. Para reactivarlo, poner la constante en `true`.
- Horario cortado (V9): un turno con pausa (`shifts.break_starts_at`/`break_ends_at`; entrada 1 = starts_at, salida 1 = break_starts_at, entrada 2 = break_ends_at, salida 2 = ends_at). Horas con `Shift.duration()` (descuenta la pausa), textos con `Shift.timeLabel`, horas con `SplitTimes.resolve`. La superposición usa el turno completo. Tipos cortados con `default_break_start/end` (tipo «Cortado» por defecto). Fichajes: un `WorkRecord` por tramo (`segment` 1/2, único por turno y tramo).
- El esquema V1 ya incluye las tablas de fases siguientes (turnos, intercambios, horas extras, notificaciones).
