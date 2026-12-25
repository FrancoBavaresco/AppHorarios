import { useState, type FormEvent } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import GoogleButton from '../../components/GoogleButton'
import GooglePasswordStep, { type GooglePending } from '../../components/GooglePasswordStep'
import ForgotLink from '../../components/ForgotLink'
import { Alert, Button, Field } from '../../components/ui'
import { useAuth } from '../../hooks/useAuth'
import AuthLayout from '../../layouts/AuthLayout'
import { ApiError } from '../../services/api'

export default function LoginPage() {
  const { login, loginWithGoogle } = useAuth()
  const navigate = useNavigate()
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const [pending, setPending] = useState<GooglePending | null>(null)

  async function attempt(run: () => Promise<void>, credential?: string) {
    setError(null)
    setBusy(true)
    try {
      await run()
      navigate('/')
    } catch (err) {
      if (credential && err instanceof ApiError && err.passwordNeed) setPending({ ...err.passwordNeed, credential })
      else setError(err instanceof ApiError ? err.message : 'No se pudo conectar con el servidor.')
    } finally {
      setBusy(false)
    }
  }

  const google = (credential: string, password?: string) => attempt(() => loginWithGoogle(credential, password), credential)

  function onSubmit(e: FormEvent) {
    e.preventDefault()
    attempt(() => login(email, password))
  }

  if (pending) {
    return (
      <GooglePasswordStep pending={pending} busy={busy} error={error}
                        onSubmit={(password) => google(pending.credential, password)}
                        onCancel={() => { setPending(null); setError(null) }} />
    )
  }

  return (
    <AuthLayout title="Iniciar sesión">
      <form onSubmit={onSubmit} className="space-y-4" noValidate>
        {error && <Alert>{error}</Alert>}
        <GoogleButton divider="below" onCredential={(c) => google(c)} />
        <Field label="Correo electrónico" name="email" type="email" autoComplete="email" required
               value={email} onChange={(e) => setEmail(e.target.value)} />
        <Field label="Contraseña" name="password" type="password" autoComplete="current-password" required
               value={password} onChange={(e) => setPassword(e.target.value)} />
        <Button type="submit" disabled={busy || !email || !password} className="w-full">
          {busy ? 'Ingresando…' : 'Ingresar'}
        </Button>
        <ForgotLink />
        <p className="text-center text-sm text-slate-600">
          ¿Tu empresa aún no usa Shift Manager? <Link to="/register" className="font-medium text-indigo-600">Registrala</Link>
        </p>
        <p className="text-center text-xs text-slate-500">¿Tu empresa ya lo usa? Pedile a tu encargado el link para sumarte.</p>
      </form>
    </AuthLayout>
  )
}
