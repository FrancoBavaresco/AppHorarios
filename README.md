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
| POST | `/api/employees` | MANAGER | Alta; devuelve un enlace de invitación (una sola vez) si la persona no tiene cuenta |
| PUT | `/api/employees/{id}` | MANAGER | Edita nombre, rol y datos laborales |
| POST | `/api/employees/{id}/deactivate`, `/activate` | MANAGER | Baja / reactivación (no hay borrado físico) |
| POST | `/api/employees/{id}/invitation` | MANAGER | Genera un enlace nuevo e invalida el anterior |
| GET | `/api/employees/{id}/history` | MANAGER | Historial de cambios (auditoría) |
| GET | `/api/invitations/{token}` | público | Datos de la invitación |
| POST | `/api/invitations/{token}/accept` | público | Crea la contraseña y abre sesión |

Las invitaciones todavía no se envían por correo: el encargado copia el enlace y lo comparte. Vencen a los `INVITATION_TTL_DAYS` días (7 por defecto) y el token se guarda solo como hash SHA-256.

## Plan

Ver SRS v1.0 — Fases 1 a 6. Fases 1 y 2 completas; siguiente: Fase 3 (calendarios).
