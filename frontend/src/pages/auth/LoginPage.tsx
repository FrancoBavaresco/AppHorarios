import { useState, type FormEvent } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import GoogleButton from '../../components/GoogleButton'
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

  async function attempt(run: () => Promise<void>) {
    setError(null)
    setBusy(true)
    try {
      await run()
      navigate('/')
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'No se pudo conectar con el servidor.')
    } finally {
      setBusy(false)
    }
  }

  function onSubmit(e: FormEvent) {
    e.preventDefault()
    attempt(() => login(email, password))
  }

  return (
    <AuthLayout title="Iniciar sesión">
      <form onSubmit={onSubmit} className="space-y-4" noValidate>
        {error && <Alert>{error}</Alert>}
        <GoogleButton divider="below" onCredential={(c) => attempt(() => loginWithGoogle(c))} />
        <Field label="Correo electrónico" name="email" type="email" autoComplete="email" required
               value={email} onChange={(e) => setEmail(e.target.value)} />
        <Field label="Contraseña" name="password" type="password" autoComplete="current-password" required
               value={password} onChange={(e) => setPassword(e.target.value)} />
        <Button type="submit" disabled={busy || !email || !password} className="w-full">
          {busy ? 'Ingresando…' : 'Ingresar'}
        </Button>
        <p className="text-center text-sm text-slate-600">
          ¿Tu empresa aún no usa Shift Manager? <Link to="/register" className="font-medium text-indigo-600">Registrala</Link>
        </p>
        <p className="text-center text-xs text-slate-500">¿Tu empresa ya lo usa? Pedile a tu encargado el link para sumarte.</p>
      </form>
    </AuthLayout>
  )
}
