import { useEffect, useState, type FormEvent } from 'react'
import { Link, useNavigate, useParams } from 'react-router-dom'
import GoogleButton from '../../components/GoogleButton'
import GooglePasswordStep, { type GooglePending } from '../../components/GooglePasswordStep'
import { Alert, Button, Field } from '../../components/ui'
import { useAuth } from '../../hooks/useAuth'
import AuthLayout from '../../layouts/AuthLayout'
import { ApiError } from '../../services/api'
import { joinApi, type JoinInfo, type JoinResult } from '../../services/join'

const EMAIL_RE = /^[^\s@]+@[^\s@]+\.[^\s@]+$/

/** Link de la empresa (compartido por WhatsApp, etc.): la persona se registra y queda esperando aprobación. */
export default function JoinPage() {
  const code = useParams().code ?? ''
  const { adopt } = useAuth()
  const navigate = useNavigate()
  const [info, setInfo] = useState<JoinInfo | null>(null)
  const [loadError, setLoadError] = useState<string | null>(null)
  const [form, setForm] = useState({ firstName: '', lastName: '', email: '', password: '' })
  const [errors, setErrors] = useState<Record<string, string>>({})
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const [pending, setPending] = useState<GooglePending | null>(null)
  const [done, setDone] = useState<JoinResult | null>(null)

  useEffect(() => {
    joinApi.info(code).then(setInfo)
      .catch((err) => setLoadError(err instanceof ApiError ? err.message : 'No se pudo conectar con el servidor.'))
  }, [code])

  const set = (k: keyof typeof form) => (e: { target: { value: string } }) => setForm({ ...form, [k]: e.target.value })

  async function finish(run: () => Promise<JoinResult>, credential?: string) {
    setError(null)
    setBusy(true)
    try {
      const r = await run()
      if (r.status === 'MEMBER' && r.token) {
        adopt(r.token)
        navigate('/', { replace: true })
      } else setDone(r)
    } catch (err) {
      if (credential && err instanceof ApiError && err.passwordNeed) setPending({ ...err.passwordNeed, credential })
      else if (err instanceof ApiError) {
        setError(err.message)
        setErrors(err.fieldErrors)
      } else setError('No se pudo conectar con el servidor.')
    } finally {
      setBusy(false)
    }
  }

  const google = (credential: string, password?: string) => finish(() => joinApi.withGoogle(code, credential, password), credential)

  function onSubmit(e: FormEvent) {
    e.preventDefault()
    const v: Record<string, string> = {}
    if (!form.firstName.trim()) v.firstName = 'Obligatorio'
    if (!form.lastName.trim()) v.lastName = 'Obligatorio'
    if (!EMAIL_RE.test(form.email)) v.email = 'Correo inválido'
    if (form.password.length < 8) v.password = 'Mínimo 8 caracteres'
    setErrors(v)
    if (Object.keys(v).length) return
    finish(() => joinApi.withPassword(code, form))
  }

  if (loadError) {
    return (
      <AuthLayout title="Unirse a una empresa">
        <div className="space-y-4">
          <Alert>{loadError}</Alert>
          <Link to="/login" className="block text-center text-sm font-medium text-indigo-600">Ir a iniciar sesión</Link>
        </div>
      </AuthLayout>
    )
  }
  if (!info) return <AuthLayout title="Unirse a una empresa"><p className="text-slate-500">Cargando…</p></AuthLayout>

  if (done) {
    return (
      <AuthLayout title="¡Solicitud enviada!">
        <div className="space-y-4 text-sm text-slate-700">
          <p>
            Le avisamos al encargado de <span className="font-semibold">{done.companyName}</span> que querés sumarte.
            Cuando apruebe tu solicitud vas a poder entrar con <span className="font-medium">{done.email}</span>.
          </p>
          <p className="text-slate-500">Mientras tanto no hace falta que hagas nada más.</p>
          <Link to="/login" className="block text-center font-medium text-indigo-600">Ir a iniciar sesión</Link>
        </div>
      </AuthLayout>
    )
  }

  if (pending) {
    return (
      <GooglePasswordStep pending={pending} busy={busy} error={error}
                        onSubmit={(password) => google(pending.credential, password)}
                        onCancel={() => { setPending(null); setError(null) }} />
    )
  }

  return (
    <AuthLayout title={`Sumate a ${info.companyName}`}>
      <div className="space-y-4">
        <p className="text-sm text-slate-600">
          Creá tu cuenta para ver tus turnos. El encargado va a confirmar tu ingreso.
        </p>
        {error && <Alert>{error}</Alert>}
        {info.googleEnabled && (
          <GoogleButton text="signup_with" divider="below" onCredential={(c) => google(c)} />
        )}
        <form onSubmit={onSubmit} className="space-y-4" noValidate>
          <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
            <Field label="Nombre" name="firstName" autoComplete="given-name" value={form.firstName} onChange={set('firstName')} error={errors.firstName} />
            <Field label="Apellido" name="lastName" autoComplete="family-name" value={form.lastName} onChange={set('lastName')} error={errors.lastName} />
          </div>
          <Field label="Correo electrónico" name="email" type="email" autoComplete="email" value={form.email} onChange={set('email')} error={errors.email} />
          <Field label="Contraseña" name="password" type="password" autoComplete="new-password" value={form.password} onChange={set('password')} error={errors.password} />
          <Button type="submit" disabled={busy} className="w-full">{busy ? 'Enviando…' : 'Pedir unirme'}</Button>
          <p className="text-center text-sm text-slate-600">
            ¿Ya tenés cuenta en Shift Manager? Usá tu mismo correo y contraseña (o Google) y quedás sumado/a a esta empresa también.
          </p>
        </form>
      </div>
    </AuthLayout>
  )
}
