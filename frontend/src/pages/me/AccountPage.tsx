import { useEffect, useState, type FormEvent } from 'react'
import { Link } from 'react-router-dom'
import { Alert, Button, Card, Field, InfoNote, Notice } from '../../components/ui'
import { useAuth } from '../../hooks/useAuth'
import { api, ApiError } from '../../services/api'
import { notificationsApi } from '../../services/schedules'
import type { TokenResponse } from '../../types/auth'
import { formatDateTime } from '../../utils/format'

interface Account { email: string; firstName: string; lastName: string; phone: string | null; hasPassword: boolean; emailEditable: boolean; erasureRequestedAt: string | null }
type Message = { ok: boolean; text: string } | null

const NO_SERVER = 'No se pudo conectar con el servidor.'

/** «Mi cuenta»: datos propios, contraseña y avisos por correo. */
export default function AccountPage() {
  const [account, setAccount] = useState<Account | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    api<Account>('/account').then(setAccount).catch((err) => setError(err instanceof ApiError ? err.message : NO_SERVER))
  }, [])

  if (!account) return error ? <Alert>{error}</Alert> : <p className="text-slate-500">Cargando…</p>
  return (
    <div className="max-w-2xl space-y-4">
      <h1 className="text-2xl font-bold">Mi cuenta</h1>
      <DataCard account={account} />
      {account.emailEditable && <FixEmailCard account={account} onChanged={(email) => setAccount({ ...account, email })} />}
      <PasswordCard hasPassword={account.hasPassword} email={account.email} />
      <EmailCard email={account.email} />
      <PersonalDataCard account={account} onChanged={setAccount} />
    </div>
  )
}

function DataCard({ account }: { account: Account }) {
  const { me, rename } = useAuth()
  const [form, setForm] = useState({ firstName: account.firstName, lastName: account.lastName, phone: account.phone ?? '' })
  const [errors, setErrors] = useState<Record<string, string>>({})
  const [message, setMessage] = useState<Message>(null)
  const [busy, setBusy] = useState(false)
  const set = (k: keyof typeof form) => (e: { target: { value: string } }) => setForm({ ...form, [k]: e.target.value })

  async function submit(e: FormEvent) {
    e.preventDefault()
    setMessage(null)
    const missing: Record<string, string> = {}
    if (!form.firstName.trim()) missing.firstName = 'Obligatorio'
    if (!form.lastName.trim()) missing.lastName = 'Obligatorio'
    setErrors(missing)
    if (Object.keys(missing).length) return
    setBusy(true)
    try {
      const saved = await api<Account>('/account', { method: 'PUT', body: JSON.stringify(form) })
      setForm({ firstName: saved.firstName, lastName: saved.lastName, phone: saved.phone ?? '' })
      rename(saved.firstName, saved.lastName)
      setMessage({ ok: true, text: 'Datos guardados.' })
    } catch (err) {
      if (err instanceof ApiError) setErrors(err.fieldErrors)
      setMessage({ ok: false, text: err instanceof ApiError ? err.message : NO_SERVER })
    } finally {
      setBusy(false)
    }
  }

  return (
    <Card>
      <form onSubmit={submit} className="space-y-4" noValidate>
        <h2 className="text-lg font-semibold">Mis datos</h2>
        {message && <Notice ok={message.ok}>{message.text}</Notice>}
        <div className="grid gap-4 sm:grid-cols-2">
          <Field label="Nombre" name="firstName" autoComplete="given-name" value={form.firstName} onChange={set('firstName')} error={errors.firstName} />
          <Field label="Apellido" name="lastName" autoComplete="family-name" value={form.lastName} onChange={set('lastName')} error={errors.lastName} />
        </div>
        <Field label="Teléfono (opcional)" name="phone" type="tel" autoComplete="tel" value={form.phone} onChange={set('phone')} error={errors.phone} />
        <p className="text-sm text-slate-600">
          Entrás con <span className="font-medium wrap-anywhere">{account.email}</span>.{!account.emailEditable && ' El correo no se puede cambiar.'}
          {(me?.companies.length ?? 0) > 1 && ' El nombre se cambia en todas tus empresas; el teléfono, solo en esta.'}
        </p>
        <Button type="submit" disabled={busy}>{busy ? 'Guardando…' : 'Guardar datos'}</Button>
      </form>
    </Card>
  )
}

/** Solo mientras el correo no está confirmado: pudo escribirse mal al registrarse. */
function FixEmailCard({ account, onChanged }: { account: Account; onChanged: (email: string) => void }) {
  const { adopt } = useAuth()
  const [form, setForm] = useState({ email: '', password: '' })
  const [errors, setErrors] = useState<Record<string, string>>({})
  const [message, setMessage] = useState<Message>(null)
  const [busy, setBusy] = useState(false)
  if (!account.hasPassword) return null

  async function submit(e: FormEvent) {
    e.preventDefault()
    setMessage(null)
    const bad: Record<string, string> = {}
    if (!form.email.trim()) bad.email = 'Escribí tu correo'
    if (!form.password) bad.password = 'Escribí tu contraseña'
    setErrors(bad)
    if (Object.keys(bad).length) return
    setBusy(true)
    try {
      const r = await api<TokenResponse>('/account/email', { method: 'POST', body: JSON.stringify(form) })
      adopt(r)
      onChanged(r.me.email)
      setForm({ email: '', password: '' })
      setMessage({ ok: true, text: `Listo: desde ahora entrás con ${r.me.email}.${r.me.verifyEmail ? ' Te mandamos un enlace ahí para confirmarlo.' : ''}` })
    } catch (err) {
      if (err instanceof ApiError) setErrors(err.fieldErrors)
      setMessage({ ok: false, text: err instanceof ApiError ? err.message : NO_SERVER })
    } finally {
      setBusy(false)
    }
  }

  return (
    <Card>
      <form onSubmit={submit} className="space-y-4" noValidate>
        <h2 className="text-lg font-semibold">Corregir mi correo</h2>
        {message && <Notice ok={message.ok}>{message.text}</Notice>}
        <p className="text-sm text-slate-600">Si <span className="font-medium wrap-anywhere">{account.email}</span> está mal escrito, cambialo ahora: una vez confirmado no se puede.</p>
        <div className="grid gap-4 sm:grid-cols-2">
          <Field label="Correo correcto" name="newEmail" type="email" autoComplete="email" value={form.email} onChange={(e) => setForm({ ...form, email: e.target.value })} error={errors.email} />
          <Field label="Tu contraseña" name="emailPassword" type="password" autoComplete="current-password" value={form.password} onChange={(e) => setForm({ ...form, password: e.target.value })} error={errors.password} />
        </div>
        <Button type="submit" disabled={busy}>{busy ? 'Guardando…' : 'Cambiar correo'}</Button>
      </form>
    </Card>
  )
}

/** Qué se guarda y el pedido de borrado: lo resuelve la empresa, desde la ficha. */
function PersonalDataCard({ account, onChanged }: { account: Account; onChanged: (a: Account) => void }) {
  const { me } = useAuth()
  const [asking, setAsking] = useState(false)
  const [password, setPassword] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  async function send(init: RequestInit) {
    setBusy(true)
    setError(null)
    try {
      onChanged(await api<Account>('/account/erasure-request', init))
      setAsking(false)
      setPassword('')
    } catch (err) {
      setError(err instanceof ApiError ? err.message : NO_SERVER)
    } finally {
      setBusy(false)
    }
  }

  return (
    <Card className="space-y-3">
      <h2 className="text-lg font-semibold">Mis datos personales</h2>
      <p className="text-sm text-slate-600"><Link to="/privacy" className="link">Qué datos se guardan y quién los ve</Link></p>
      {error && <Alert>{error}</Alert>}
      {me?.role === 'OWNER' ? (
        <p className="text-sm text-slate-600">Como dueño no podés pedir el borrado: primero pasale el rol a un encargado desde «Empresa».</p>
      ) : account.erasureRequestedAt ? (
        <>
          <InfoNote>Pediste que se borren tus datos en {me?.companyName} el {formatDateTime(account.erasureRequestedAt)}. Falta que te respondan; mientras tanto seguís entrando como siempre.</InfoNote>
          <button type="button" disabled={busy} onClick={() => send({ method: 'DELETE' })} className="text-sm link">Retirar el pedido</button>
        </>
      ) : asking ? (
        <form className="space-y-4" noValidate onSubmit={(e) => { e.preventDefault(); if (password) send({ method: 'POST', body: JSON.stringify({ password }) }); else setError('Escribí tu contraseña.') }}>
          <p className="text-sm text-slate-700">Le avisamos a quien administra {me?.companyName}. Si lo acepta, te da de baja y se borran tu nombre, correo, teléfono, notas y motivos de ausencias en esta empresa. Tus turnos y horas quedan sin nombre. No se puede deshacer.</p>
          <Field label="Tu contraseña" name="erasurePassword" type="password" autoComplete="current-password" value={password} onChange={(e) => setPassword(e.target.value)} />
          <div className="flex flex-wrap items-center gap-4">
            <Button type="submit" disabled={busy}>{busy ? 'Enviando…' : 'Enviar pedido'}</Button>
            <button type="button" className="text-sm link" onClick={() => { setAsking(false); setPassword(''); setError(null) }}>Cancelar</button>
          </div>
        </form>
      ) : (
        <button type="button" onClick={() => setAsking(true)} className="rounded-lg border border-slate-300 bg-surface px-3 py-1.5 text-sm font-medium hover:bg-slate-50 max-sm:min-h-11">Pedir que se borren mis datos</button>
      )}
    </Card>
  )
}

const EMPTY = { current: '', next: '', repeat: '' }

function PasswordCard({ hasPassword, email }: { hasPassword: boolean; email: string }) {
  const { adopt } = useAuth()
  const [form, setForm] = useState(EMPTY)
  const [errors, setErrors] = useState<Partial<typeof EMPTY>>({})
  const [message, setMessage] = useState<Message>(null)
  const [busy, setBusy] = useState(false)
  const set = (k: keyof typeof EMPTY) => (e: { target: { value: string } }) => setForm({ ...form, [k]: e.target.value })

  async function submit(e: FormEvent) {
    e.preventDefault()
    setMessage(null)
    const bad: Partial<typeof EMPTY> = {}
    if (!form.current) bad.current = 'Escribí tu contraseña actual'
    if (form.next.length < 8) bad.next = 'Al menos 8 caracteres'
    else if (form.next !== form.repeat) bad.repeat = 'Las contraseñas no coinciden'
    setErrors(bad)
    if (Object.keys(bad).length) return
    setBusy(true)
    try {
      adopt(await api<TokenResponse>('/account/password', {
        method: 'POST', body: JSON.stringify({ currentPassword: form.current, newPassword: form.next }),
      }))
      setForm(EMPTY)
      setMessage({ ok: true, text: 'Contraseña cambiada. Si tenías la sesión abierta en otro dispositivo, se cerró.' })
    } catch (err) {
      if (err instanceof ApiError) setErrors({ next: err.fieldErrors.newPassword })
      setMessage({ ok: false, text: err instanceof ApiError ? err.message : NO_SERVER })
    } finally {
      setBusy(false)
    }
  }

  return (
    <Card>
      <form onSubmit={submit} className="space-y-4" noValidate>
        <h2 className="text-lg font-semibold">Cambiar contraseña</h2>
        {!hasPassword ? <InfoNote>Tu cuenta todavía no tiene contraseña. Salí y volvé a entrar con Google: ahí te va a pedir que elijas una.</InfoNote> : (
          <>
            {message && <Notice ok={message.ok}>{message.text}</Notice>}
            {/* para que el administrador de contraseñas sepa de qué cuenta es */}
            <input type="text" name="username" autoComplete="username" value={email} readOnly hidden />
            <Field label="Contraseña actual" name="current" type="password" autoComplete="current-password" value={form.current} onChange={set('current')} error={errors.current} />
            <div className="grid gap-4 sm:grid-cols-2">
              <Field label="Contraseña nueva" name="next" type="password" autoComplete="new-password" value={form.next} onChange={set('next')} error={errors.next} />
              <Field label="Repetir contraseña nueva" name="repeat" type="password" autoComplete="new-password" value={form.repeat} onChange={set('repeat')} error={errors.repeat} />
            </div>
            <p className="text-sm text-slate-600">Al cambiarla se cierra tu sesión en los demás dispositivos.</p>
            <Button type="submit" disabled={busy}>{busy ? 'Cambiando…' : 'Cambiar contraseña'}</Button>
          </>
        )}
      </form>
    </Card>
  )
}

function EmailCard({ email }: { email: string }) {
  const [prefs, setPrefs] = useState<{ emailNotifications: boolean; mailEnabled: boolean } | null>(null)
  const [error, setError] = useState(false)
  useEffect(() => { notificationsApi.preferences().then(setPrefs).catch(() => setError(true)) }, [])

  function toggle(on: boolean) {
    setError(false)
    notificationsApi.setEmail(on).then(setPrefs).catch(() => setError(true))
  }

  return (
    <Card>
      <h2 className="text-lg font-semibold">Avisos por correo</h2>
      {error && <div className="mt-3"><Alert>No se pudo leer o guardar esta opción. Probá de nuevo.</Alert></div>}
      {prefs && (
        <label className="mt-2 flex min-h-11 items-center gap-3 text-sm">
          <input type="checkbox" className="h-5 w-5 shrink-0" checked={prefs.emailNotifications} disabled={!prefs.mailEnabled}
                 onChange={(e) => toggle(e.target.checked)} />
          <span>
            Recibir los avisos de la app también en <span className="wrap-anywhere">{email}</span>
            {!prefs.mailEnabled && <span className="block text-slate-600">El envío de correos todavía no está configurado en el servidor.</span>}
          </span>
        </label>
      )}
    </Card>
  )
}
