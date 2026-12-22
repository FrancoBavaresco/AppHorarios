import { useState, type FormEvent } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import GoogleButton from '../../components/GoogleButton'
import GooglePasswordStep, { type GooglePending } from '../../components/GooglePasswordStep'
import { Alert, Button, Field } from '../../components/ui'
import { useAuth } from '../../hooks/useAuth'
import AuthLayout from '../../layouts/AuthLayout'
import { ApiError } from '../../services/api'
import { DEFAULT_TIME_ZONE, zoneOptions } from '../../utils/timezones'

const EMAIL_RE = /^[^\s@]+@[^\s@]+\.[^\s@]+$/

export default function RegisterPage() {
  const { register, registerWithGoogle } = useAuth()
  const navigate = useNavigate()
  const [form, setForm] = useState({
    companyName: '', timeZone: DEFAULT_TIME_ZONE, firstName: '', lastName: '', email: '', password: '',
  })
  const [errors, setErrors] = useState<Record<string, string>>({})
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const [pending, setPending] = useState<GooglePending | null>(null)

  const set = (k: keyof typeof form) => (e: { target: { value: string } }) => setForm({ ...form, [k]: e.target.value })

  function validate() {
    const v: Record<string, string> = {}
    if (!form.companyName.trim()) v.companyName = 'Ingresá el nombre de la empresa'
    if (!form.firstName.trim()) v.firstName = 'Obligatorio'
    if (!form.lastName.trim()) v.lastName = 'Obligatorio'
    if (!EMAIL_RE.test(form.email)) v.email = 'Correo inválido'
    if (form.password.length < 8) v.password = 'Mínimo 8 caracteres'
    return v
  }

  async function onSubmit(e: FormEvent) {
    e.preventDefault()
    setError(null)
    const v = validate()
    setErrors(v)
    if (Object.keys(v).length) return
    setBusy(true)
    try {
      await register(form)
      navigate('/')
    } catch (err) {
      if (err instanceof ApiError) {
        setError(err.message)
        setErrors(err.fieldErrors)
      } else setError('No se pudo conectar con el servidor.')
    } finally {
      setBusy(false)
    }
  }

  /** Con Google solo hacen falta la empresa y la zona: nombre y correo salen de la cuenta de Google; la contraseña se elige en el paso siguiente. */
  async function onGoogle(credential: string, password?: string) {
    setError(null)
    if (!form.companyName.trim()) {
      setErrors({ companyName: 'Ingresá el nombre de la empresa' })
      return setError('Completá el nombre de la empresa y volvé a tocar «Continuar con Google».')
    }
    setBusy(true)
    try {
      await registerWithGoogle(credential, form.companyName, form.timeZone, password)
      navigate('/')
    } catch (err) {
      if (err instanceof ApiError && err.passwordNeed) setPending({ ...err.passwordNeed, credential })
      else setError(err instanceof ApiError ? err.message : 'No se pudo conectar con el servidor.')
    } finally {
      setBusy(false)
    }
  }

  if (pending) {
    return (
      <GooglePasswordStep pending={pending} busy={busy} error={error}
                        onSubmit={(password) => onGoogle(pending.credential, password)}
                        onCancel={() => { setPending(null); setError(null) }} />
    )
  }

  return (
    <AuthLayout title="Registrar empresa">
      <form onSubmit={onSubmit} className="space-y-4" noValidate>
        {error && <Alert>{error}</Alert>}
        <Field label="Nombre de la empresa" name="companyName" value={form.companyName} onChange={set('companyName')} error={errors.companyName} />
        <div className="space-y-1">
          <label htmlFor="timeZone" className="block text-sm font-medium text-slate-700">Zona horaria</label>
          <select id="timeZone" value={form.timeZone} onChange={set('timeZone')}
                  className="block w-full rounded-lg border border-slate-300 bg-surface px-3 py-2 text-sm">
            {zoneOptions(DEFAULT_TIME_ZONE).map((tz) => <option key={tz} value={tz}>{tz}</option>)}
          </select>
          {errors.timeZone && <p className="text-xs text-red-600">{errors.timeZone}</p>}
        </div>
        <GoogleButton text="signup_with" divider="below" onCredential={(c) => onGoogle(c)} />
        <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
          <Field label="Nombre" name="firstName" autoComplete="given-name" value={form.firstName} onChange={set('firstName')} error={errors.firstName} />
          <Field label="Apellido" name="lastName" autoComplete="family-name" value={form.lastName} onChange={set('lastName')} error={errors.lastName} />
        </div>
        <Field label="Correo electrónico" name="email" type="email" autoComplete="email" value={form.email} onChange={set('email')} error={errors.email} />
        <Field label="Contraseña" name="password" type="password" autoComplete="new-password" value={form.password} onChange={set('password')} error={errors.password} />
        <Button type="submit" disabled={busy} className="w-full">{busy ? 'Creando…' : 'Crear empresa'}</Button>
        <p className="text-center text-sm text-slate-600">
          ¿Ya tenés cuenta? <Link to="/login" className="font-medium text-indigo-600">Iniciá sesión</Link>
        </p>
      </form>
    </AuthLayout>
  )
}
