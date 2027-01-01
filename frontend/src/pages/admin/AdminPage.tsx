import { useCallback, useEffect, useState, type FormEvent, type ReactNode } from 'react'
import { Link, Route, Routes, useNavigate, useParams } from 'react-router-dom'
import { confirmAction } from '../../components/confirm'
import { Alert, Button, Card, Field } from '../../components/ui'
import ThemeToggle from '../../components/ThemeToggle'
import { ApiError } from '../../services/api'
import { adminApi, adminToken, type ActionResult, type CompanyDetail, type CompanyRow, type MonthStatus } from '../../services/admin'
import { formatDateTime } from '../../utils/format'
import { actionLabels } from '../../utils/history'
import { issueKind } from '../../components/schedule/issueKinds'

/**
 * Panel de soporte de la plataforma (nivel 1): lista de empresas y diagnóstico, solo lectura y sin datos personales.
 * Sesión propia (contraseña + código de app autenticadora), separada de la de empresa.
 */
/** Cantidad de alertas del mes por tipo (sin nombres: el nivel 1 no muestra datos personales). */
function AlertCounts({ alerts }: { alerts?: Record<string, number> }) {
  const list = Object.entries(alerts ?? {})
  const total = list.reduce((n, [, c]) => n + c, 0)
  return (
    <span className="flex w-full flex-wrap items-center gap-1.5 text-xs">
      {total === 0 ? <span className="text-green-700">Sin alertas este mes</span> : (
        <>
          <span className="font-medium text-slate-600">{total} {total === 1 ? 'alerta' : 'alertas'}:</span>
          {list.map(([code, n]) => {
            const k = issueKind(code)
            return <span key={code} className={`inline-flex items-center gap-1 rounded-full px-2 py-0.5 font-medium ring-1 ${k.tag}`}><span aria-hidden className={`h-2 w-2 rounded-full ${k.dot}`} />{k.label} {n}</span>
          })}
        </>
      )}
    </span>
  )
}

export default function AdminPage() {
  const [authed, setAuthed] = useState(!!adminToken.get())
  const [email, setEmail] = useState<string | null>(null)

  useEffect(() => {
    if (!authed) return
    adminApi.me().then((m) => setEmail(m.email)).catch(() => setAuthed(false))
  }, [authed])

  if (!authed) return <AdminLogin onDone={() => setAuthed(true)} />
  return (
    <div className="min-h-svh">
      <header className="bg-neutral-900 text-white">
        <div className="mx-auto flex max-w-6xl items-center justify-between gap-3 px-4 py-3">
          <Link to="/admin" className="font-bold">Shift Manager <span className="ml-1 rounded bg-indigo-600 px-1.5 py-0.5 text-xs">Soporte</span></Link>
          <div className="flex items-center gap-3 text-sm">
            <ThemeToggle />
            <span className="hidden text-neutral-300 sm:inline">{email}</span>
            <button className="text-neutral-300 hover:text-white" onClick={() => { adminToken.clear(); setAuthed(false) }}>Salir</button>
          </div>
        </div>
      </header>
      <main className="mx-auto max-w-6xl space-y-4 px-4 py-6">
        <p className="rounded-lg border border-slate-200 bg-surface px-3 py-2 text-xs text-slate-500">
          Vista de soporte de solo lectura: cifras y estados de cada empresa, sin nombres ni datos del personal. Cada consulta queda registrada.
        </p>
        <Routes>
          <Route index element={<Companies onLogout={() => setAuthed(false)} />} />
          <Route path="companies/:id" element={<Company onLogout={() => setAuthed(false)} />} />
        </Routes>
      </main>
    </div>
  )
}

function AdminLogin({ onDone }: { onDone: () => void }) {
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [code, setCode] = useState('')
  const [step, setStep] = useState<'password' | 'setup' | 'code' | 'enroll'>('password')
  const [setupCode, setSetupCode] = useState('')
  const [secret, setSecret] = useState<{ key: string; url: string } | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  async function submit(e: FormEvent) {
    e.preventDefault()
    setBusy(true)
    setError(null)
    try {
      const r = await adminApi.login(email, password, step === 'code' || step === 'enroll' ? code : undefined, setupCode.trim() || undefined)
      if (r.status === 'OK' && r.accessToken) { adminToken.set(r.accessToken); onDone(); return }
      if (r.status === 'ENROLL') { setSecret({ key: r.secret ?? '', url: r.otpauthUrl ?? '' }); setStep('enroll') }
      else setStep(r.status === 'SETUP_REQUIRED' ? 'setup' : 'code')
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'No se pudo conectar con el servidor.')
      setCode('')
    } finally {
      setBusy(false)
    }
  }

  return (
    <main className="flex min-h-svh items-center justify-center px-4 py-10">
      <div className="w-full max-w-md">
        <p className="mb-2 text-center text-sm font-semibold tracking-wide text-indigo-600">SHIFT MANAGER · SOPORTE</p>
        <h1 className="mb-6 text-center text-2xl font-bold">Panel de administración</h1>
        <form onSubmit={submit} className="space-y-4 rounded-xl border border-slate-200 bg-surface p-6 shadow-sm">
          {error && <Alert>{error}</Alert>}
          {step === 'password' ? (
            <>
              <Field label="Correo" name="email" type="email" autoComplete="username" value={email} onChange={(e) => setEmail(e.target.value)} required />
              <Field label="Contraseña" name="password" type="password" autoComplete="current-password" value={password} onChange={(e) => setPassword(e.target.value)} required />
            </>
          ) : step === 'setup' ? (
            <>
              <p className="text-sm text-slate-600">
                Primer ingreso: para comprobar que administrás el servidor, pegá el código de activación que quedó escrito
                en el registro (log) del backend, en la línea «Panel de soporte: código de activación».
              </p>
              <Field label="Código de activación" name="setupCode" autoComplete="off" autoFocus
                     value={setupCode} onChange={(e) => setSetupCode(e.target.value)} required />
            </>
          ) : (
            <>
              {step === 'enroll' && secret && (
                <div className="space-y-2 text-sm">
                  <p className="font-medium">Primer ingreso: activá la verificación en dos pasos</p>
                  <ol className="list-decimal space-y-1 pl-5 text-slate-600">
                    <li>Abrí una app autenticadora (Google Authenticator, Authy, Microsoft Authenticator).</li>
                    <li>Agregá una cuenta con esta clave (o tocá el enlace desde el celular):</li>
                  </ol>
                  <p className="select-all break-all rounded-lg bg-slate-100 px-3 py-2 text-center font-mono text-base tracking-widest">
                    {secret.key.match(/.{1,4}/g)?.join(' ')}
                  </p>
                  <a href={secret.url} className="block text-center link">Abrir en la app autenticadora</a>
                  <p className="text-slate-600">3. Escribí el código de 6 dígitos que te muestra la app.</p>
                </div>
              )}
              {step === 'code' && <p className="text-sm text-slate-600">Escribí el código de 6 dígitos de tu app autenticadora.</p>}
              <Field label="Código" name="code" inputMode="numeric" autoComplete="one-time-code" maxLength={6} autoFocus
                     value={code} onChange={(e) => setCode(e.target.value.replace(/\D/g, ''))} required />
            </>
          )}
          <Button type="submit" disabled={busy} className="w-full">{busy ? 'Verificando…' : step === 'password' || step === 'setup' ? 'Continuar' : 'Ingresar'}</Button>
          {step !== 'password' && (
            <button type="button" className="w-full text-sm text-slate-500 hover:underline" onClick={() => { setStep('password'); setCode(''); setSetupCode(''); setError(null) }}>Volver</button>
          )}
        </form>
      </div>
    </main>
  )
}

/** Carga datos del panel; un 401 (sesión vencida o sin permiso) vuelve al ingreso. */
function useAdminData<T>(load: () => Promise<T>, onLogout: () => void) {
  const [data, setData] = useState<T | null>(null)
  const [error, setError] = useState<string | null>(null)
  const run = useCallback(() => {
    load().then(setData).catch((err) => {
      if (err instanceof ApiError && err.status === 401) onLogout()
      else setError(err instanceof ApiError ? err.message : 'No se pudo cargar.')
    })
  }, [load, onLogout])
  useEffect(() => { run() }, [run])
  return { data, error, reload: run }
}

function Stat({ label, value, tone }: { label: string; value: ReactNode; tone?: 'bad' | 'warn' }) {
  return (
    <div className="rounded-xl border border-slate-200 bg-surface p-4">
      <p className="text-xs uppercase tracking-wide text-slate-500">{label}</p>
      <p className={`mt-1 text-2xl font-semibold tabular-nums ${tone === 'bad' ? 'text-red-600' : tone === 'warn' ? 'text-amber-600' : ''}`}>{value}</p>
    </div>
  )
}

/** Última copia de la base: con más de 36 h (se hace una por día) o un error posterior, hay que revisarla. */
function BackupStat({ at, errorAt }: { at: string | null; errorAt: string | null }) {
  const [now] = useState(() => Date.now())
  const failed = errorAt !== null && (at === null || errorAt > at)
  const old = at === null || now - Date.parse(at) > 36 * 3600_000
  return (
    <div className="rounded-xl border border-slate-200 bg-surface p-4 sm:col-span-4">
      <p className="text-xs uppercase tracking-wide text-slate-500">Última copia de la base</p>
      <p className={`mt-1 font-semibold ${failed || old ? 'text-red-600' : ''}`}>
        {at ? formatDateTime(at) : 'Todavía no hay ninguna registrada'}
        {failed && ` · falló el ${formatDateTime(errorAt)}`}
        {!failed && at && old && ' · está atrasada'}
      </p>
    </div>
  )
}

function Companies({ onLogout }: { onLogout: () => void }) {
  const overview = useAdminData(adminApi.overview, onLogout)
  const list = useAdminData(adminApi.companies, onLogout)
  const [q, setQ] = useState('')
  const navigate = useNavigate()
  const rows = (list.data ?? []).filter((c) => c.name.toLowerCase().includes(q.trim().toLowerCase()))

  return (
    <div className="space-y-4">
      <h1 className="text-2xl font-bold">Empresas</h1>
      {overview.data && (
        <div className="grid gap-3 sm:grid-cols-4">
          <Stat label="Empresas" value={overview.data.companies} />
          <Stat label="Activas" value={overview.data.activeCompanies} />
          <Stat label="Usuarios" value={overview.data.users} />
          <Stat label="Correo del servidor" value={overview.data.mailEnabled ? 'Activo' : 'Apagado'} tone={overview.data.mailEnabled ? undefined : 'warn'} />
          <BackupStat at={overview.data.lastBackupAt} errorAt={overview.data.lastBackupErrorAt} />
        </div>
      )}
      {(list.error || overview.error) && <Alert>{list.error ?? overview.error}</Alert>}
      <input value={q} onChange={(e) => setQ(e.target.value)} placeholder="Buscar empresa" aria-label="Buscar empresa"
             className="w-full max-w-sm rounded-lg border border-slate-300 bg-surface px-3 py-2 text-sm" />
      <Card className="overflow-x-auto p-0">
        {!list.data ? <p className="p-4 text-slate-500">Cargando…</p> : rows.length === 0 ? <p className="p-4 text-sm text-slate-500">Sin resultados.</p> : (
          <table className="w-full text-sm">
            <thead className="bg-slate-50 text-left text-xs uppercase tracking-wide text-slate-500">
              <tr>
                <th className="px-4 py-3">Empresa</th>
                <th className="px-4 py-3 text-right">Sucursales</th>
                <th className="px-4 py-3 text-right">Empleados</th>
                <th className="px-4 py-3 text-right">Dueño / encargados</th>
                <th className="px-4 py-3">Última actividad</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {rows.map((c: CompanyRow) => (
                <tr key={c.id} className="cursor-pointer hover:bg-slate-50" onClick={() => navigate(`/admin/companies/${c.id}`)}>
                  <td className="px-4 py-3">
                    <Link to={`/admin/companies/${c.id}`} className="font-medium link">{c.name}</Link>
                    {!c.active && <span className="ml-2 rounded bg-red-50 px-1.5 py-0.5 text-xs text-red-700 ring-1 ring-red-200">Desactivada</span>}
                    <div className="text-xs text-slate-500">Alta {formatDateTime(c.createdAt)} · {c.timeZone}</div>
                  </td>
                  <td className="px-4 py-3 text-right tabular-nums">{c.branches}</td>
                  <td className="px-4 py-3 text-right tabular-nums">{c.employees}</td>
                  <td className={`px-4 py-3 text-right tabular-nums ${c.managers === 0 ? 'font-semibold text-red-600' : ''}`}>{c.managers}</td>
                  <td className="px-4 py-3 text-slate-600">{c.lastActivity ? formatDateTime(c.lastActivity) : '—'}</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </Card>
    </div>
  )
}

/** Movimientos que no tienen etiqueta en el historial de la app (solo el tipo, nunca el detalle). */
const ACTIVITY: Record<string, string> = {
  COMPANY_REGISTERED: 'Empresa registrada', COMPANY_UPDATED: 'Datos de la empresa modificados',
  EMPLOYEE_CREATED: 'Alta de empleado', EMPLOYEE_UPDATED: 'Datos de empleado modificados',
  EMPLOYEE_DEACTIVATED: 'Baja de empleado', EMPLOYEE_ACTIVATED: 'Empleado reactivado',
  EMPLOYEE_TRANSFERRED: 'Traslado de sucursal', TRANSFER_CANCELLED: 'Traslado cancelado', OWNERSHIP_TRANSFERRED: 'Cambio de dueño', ERASURE_REQUESTED: 'Pedido de borrado de datos', ERASURE_CANCELLED: 'Pedido de borrado retirado', PERSON_ERASED: 'Datos personales borrados', INVITATION_RESENT: 'Invitación reenviada',
  INVITATION_ACCEPTED: 'Invitación aceptada', JOIN_REQUESTED: 'Pedido para sumarse',
  JOIN_APPROVED: 'Pedido aprobado', JOIN_REJECTED: 'Pedido rechazado', JOIN_LINK_REGENERATED: 'Link para sumarse renovado',
  SHIFT_TYPE_CREATED: 'Plantilla de turno creada', SHIFT_TYPE_UPDATED: 'Plantilla de turno modificada',
  SHIFT_SWAPPED: 'Intercambio aprobado', SWAP_REQUESTED: 'Intercambio pedido', SWAP_CANCELLED: 'Intercambio cancelado',
  SWAP_INVALIDATED: 'Intercambio invalidado', OVERTIME_REQUESTED: 'Horas extras pedidas',
  OVERTIME_RECORDED: 'Horas extras cargadas', OVERTIME_CANCELLED: 'Horas extras canceladas',
  WORK_RECORDED: 'Horas registradas', WORK_RECORD_UPDATED: 'Registro de horas modificado',
  WORK_RECORD_DELETED: 'Registro de horas borrado', WORK_RECORDS_IMPORTED: 'Horas importadas',
  CLOCK_IN: 'Fichaje de entrada', CLOCK_OUT: 'Fichaje de salida',
}
const activityLabel = (code: string) => ACTIVITY[code] ?? actionLabels[code] ?? code

const MONTHS = ['ene', 'feb', 'mar', 'abr', 'may', 'jun', 'jul', 'ago', 'sep', 'oct', 'nov', 'dic']
function MonthPill({ m }: { m: MonthStatus }) {
  const label = `${MONTHS[m.month - 1]} ${m.year}`
  const style = m.status === 'PUBLISHED' ? 'bg-green-50 text-green-700 ring-green-200'
    : m.status === 'DRAFT' ? 'bg-amber-50 text-amber-800 ring-amber-200' : 'bg-slate-100 text-slate-500 ring-slate-200'
  const text = m.status === 'PUBLISHED' ? `Publicado v${m.version ?? 1}` : m.status === 'DRAFT' ? 'Borrador' : 'Sin crear'
  return <span className={`whitespace-nowrap rounded px-1.5 py-0.5 text-xs ring-1 ${style}`} title={m.publishedAt ? `Publicado ${formatDateTime(m.publishedAt)}` : undefined}>{label}: {text}</span>
}

const FINDING_STYLE = {
  ERROR: 'border-red-200 bg-red-50 text-red-800',
  WARNING: 'border-amber-200 bg-amber-50 text-amber-900',
  INFO: 'border-slate-200 bg-slate-50 text-slate-700',
}
const FINDING_LABEL = { ERROR: 'Problema', WARNING: 'Revisar', INFO: 'Info' }

function Company({ onLogout }: { onLogout: () => void }) {
  const id = Number(useParams().id)
  const load = useCallback(() => adminApi.company(id), [id])
  const { data, error, reload } = useAdminData<CompanyDetail>(load, onLogout)

  if (error) return <Alert>{error}</Alert>
  if (!data) return <p className="text-slate-500">Cargando…</p>
  const { company: c, people: p } = data

  return (
    <div className="space-y-4">
      <Link to="/admin" className="text-sm link">← Empresas</Link>
      <div>
        <h1 className="text-2xl font-bold">{c.name}</h1>
        <p className="text-sm text-slate-500">Alta {formatDateTime(c.createdAt)} · {c.timeZone} · link para sumarse {c.joinEnabled ? 'activo' : 'apagado'}
          {c.lastActivity && <> · última actividad {formatDateTime(c.lastActivity)}</>}</p>
      </div>

      <Card>
        <h2 className="mb-3 font-semibold">Diagnóstico</h2>
        <ul className="space-y-2">
          {data.findings.map((f, i) => (
            <li key={i} className={`flex gap-2 rounded-lg border px-3 py-2 text-sm ${FINDING_STYLE[f.level]}`}>
              <span className="font-semibold">{FINDING_LABEL[f.level]}:</span><span>{f.message}</span>
            </li>
          ))}
        </ul>
      </Card>

      <div className="grid gap-3 sm:grid-cols-3 lg:grid-cols-6">
        <Stat label="Dueño" value={p.owners} tone={p.owners === 0 ? 'bad' : undefined} />
        <Stat label="Encargados" value={p.managers} />
        <Stat label="Empleados" value={p.employees} />
        <Stat label="Sin activar" value={p.invited} tone={p.invited ? 'warn' : undefined} />
        <Stat label="De baja" value={p.inactive} />
        <Stat label="Bloqueados ahora" value={data.lockedAccounts} tone={data.lockedAccounts ? 'warn' : undefined} />
      </div>

      <Card className="p-0">
        <h2 className="border-b border-slate-100 px-4 py-3 font-semibold">Sucursales y horarios <span className="text-xs font-normal text-slate-500">· alertas del mes actual, solo cantidades</span></h2>
        <ul className="divide-y divide-slate-100">
          {data.branches.map((b) => (
            <li key={b.id} className="flex flex-wrap items-center justify-between gap-2 px-4 py-3 text-sm">
              <span className="font-medium">{b.name}{!b.active && <span className="ml-2 text-xs text-slate-500">(desactivada)</span>}
                <span className="ml-2 text-xs font-normal text-slate-500">{b.staff} {b.staff === 1 ? 'empleado' : 'empleados'}</span></span>
              <span className="flex flex-wrap gap-1.5"><MonthPill m={b.current} /><MonthPill m={b.next} /></span>
              <AlertCounts alerts={b.alerts} />
            </li>
          ))}
        </ul>
      </Card>

      <SupportActions detail={data} onDone={reload} onLogout={onLogout} />

      <div className="grid gap-4 lg:grid-cols-2">
        <Card>
          <h2 className="mb-3 font-semibold">Accesos y avisos</h2>
          <dl className="grid grid-cols-[1fr_auto] gap-x-4 gap-y-2 text-sm">
            <dt className="text-slate-600">Invitaciones abiertas</dt><dd className="text-right tabular-nums">{data.openInvitations}</dd>
            <dt className="text-slate-600">Invitaciones vencidas sin aceptar</dt><dd className={`text-right tabular-nums ${data.expiredInvitations ? 'font-semibold text-amber-600' : ''}`}>{data.expiredInvitations}</dd>
            <dt className="text-slate-600">Pedidos para sumarse pendientes</dt><dd className="text-right tabular-nums">{data.pendingJoinRequests}</dd>
            <dt className="text-slate-600">Con avisos por correo apagados</dt><dd className="text-right tabular-nums">{data.emailNotificationsOff}</dd>
            <dt className="text-slate-600">Correo del servidor</dt><dd className="text-right">{data.mailEnabled ? 'Activo' : 'Apagado'}</dd>
          </dl>
        </Card>
        <Card>
          <h2 className="mb-3 font-semibold">Actividad reciente</h2>
          {data.recentActivity.length === 0 ? <p className="text-sm text-slate-500">Sin actividad registrada.</p> : (
            <ul className="space-y-1.5 text-sm">
              {data.recentActivity.map((a, i) => (
                <li key={i} className="flex justify-between gap-3">
                  <span>{activityLabel(a.action)}</span>
                  <span className="whitespace-nowrap text-slate-500">{formatDateTime(a.at)}</span>
                </li>
              ))}
            </ul>
          )}
        </Card>
      </div>
    </div>
  )
}

const ACTION_LABEL: Record<string, string> = { unlock: 'Desbloquear', resend: 'Reenviar', reset: 'Mandar enlace' }

/**
 * Acciones seguras: desbloquear ingresos, reenviar invitaciones vencidas y mandar un enlace para elegir contraseña.
 * Nada de esto muestra contraseñas ni enlaces: lo que se envía va al correo de la persona.
 */
function SupportActions({ detail, onDone, onLogout }: { detail: CompanyDetail; onDone: () => void; onLogout: () => void }) {
  const id = detail.company.id
  const [busy, setBusy] = useState<string | null>(null)
  const [result, setResult] = useState<{ ok: boolean; text: string } | null>(null)
  const [email, setEmail] = useState('')

  async function run(key: string, question: string, action: () => Promise<ActionResult>) {
    if (!(await confirmAction({ title: question, action: ACTION_LABEL[key] }))) return
    setBusy(key)
    setResult(null)
    try {
      const r = await action()
      setResult({ ok: true, text: r.message })
      if (key === 'reset') setEmail('')
      onDone()
    } catch (err) {
      if (err instanceof ApiError && err.status === 401) return onLogout()
      setResult({ ok: false, text: err instanceof ApiError ? err.message : 'No se pudo completar la acción.' })
    } finally {
      setBusy(null)
    }
  }

  const noMail = !detail.mailEnabled
  return (
    <Card>
      <h2 className="font-semibold">Acciones de soporte</h2>
      <p className="mb-3 text-xs text-slate-500">No muestran contraseñas ni enlaces: lo que se envía llega al correo de la persona. Cada acción queda registrada.</p>
      {result && (
        <p className={`mb-3 rounded-lg border px-3 py-2 text-sm ${result.ok ? 'border-green-200 bg-green-50 text-green-800' : 'border-red-200 bg-red-50 text-red-800'}`} role="status">{result.text}</p>
      )}
      <div className="grid gap-3 md:grid-cols-3">
        <div className="space-y-2 rounded-lg border border-slate-200 p-3">
          <p className="text-sm font-medium">Desbloquear ingresos</p>
          <p className="text-xs text-slate-500">Libera las cuentas frenadas por contraseñas erróneas sin esperar 15 minutos.</p>
          <Button className="w-full" disabled={busy !== null || detail.lockedAccounts === 0}
                  onClick={() => run('unlock', '¿Desbloquear las cuentas frenadas de esta empresa?', () => adminApi.unlock(id))}>
            {busy === 'unlock' ? 'Desbloqueando…' : detail.lockedAccounts ? `Desbloquear (${detail.lockedAccounts})` : 'Nada bloqueado'}
          </Button>
        </div>
        <div className="space-y-2 rounded-lg border border-slate-200 p-3">
          <p className="text-sm font-medium">Reenviar invitaciones vencidas</p>
          <p className="text-xs text-slate-500">Manda una invitación nueva por correo a quien no llegó a crear su cuenta.</p>
          <Button className="w-full" disabled={busy !== null || noMail || detail.expiredInvitations === 0}
                  onClick={() => run('resend', `¿Reenviar ${detail.expiredInvitations} invitación(es) vencida(s) por correo?`, () => adminApi.resendInvitations(id))}>
            {busy === 'resend' ? 'Enviando…' : noMail ? 'Correo apagado' : detail.expiredInvitations ? `Reenviar (${detail.expiredInvitations})` : 'No hay vencidas'}
          </Button>
        </div>
        <form className="space-y-2 rounded-lg border border-slate-200 p-3"
              onSubmit={(e) => { e.preventDefault(); run('reset', `¿Mandar a ${email.trim()} un enlace para elegir contraseña nueva?`, () => adminApi.passwordReset(id, email)) }}>
          <p className="text-sm font-medium">Restablecer contraseña</p>
          <p className="text-xs text-slate-500">Escribí el correo de quien pidió ayuda: le llega un enlace que vence en 1 hora.</p>
          <input type="email" required value={email} onChange={(e) => setEmail(e.target.value)} placeholder="correo@ejemplo.com"
                 aria-label="Correo de la persona" disabled={noMail}
                 className="w-full rounded-lg border border-slate-300 bg-surface px-3 py-2 text-sm" />
          <Button type="submit" className="w-full" disabled={busy !== null || noMail || !email.trim()}>
            {busy === 'reset' ? 'Enviando…' : noMail ? 'Correo apagado' : 'Enviar enlace'}
          </Button>
        </form>
      </div>
    </Card>
  )
}
