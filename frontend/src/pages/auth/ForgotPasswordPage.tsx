import { useState, type FormEvent } from 'react'
import { Link } from 'react-router-dom'
import { Alert, Button, Field } from '../../components/ui'
import AuthLayout from '../../layouts/AuthLayout'
import { api, ApiError } from '../../services/api'

/** «Olvidé mi contraseña»: pide el enlace, que llega al correo. No revela si la cuenta existe. */
export default function ForgotPasswordPage() {
  const [email, setEmail] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const [sent, setSent] = useState(false)

  async function onSubmit(e: FormEvent) {
    e.preventDefault()
    setError(null)
    setBusy(true)
    try {
      await api<void>('/auth/password-reset', { method: 'POST', body: JSON.stringify({ email: email.trim() }) })
      setSent(true)
    } catch (err) {
      setError(err instanceof ApiError ? err.fieldErrors.email ?? err.message : 'No se pudo conectar con el servidor.')
    } finally {
      setBusy(false)
    }
  }

  const toLogin = <Link to="/login" className="block text-center text-sm font-medium text-indigo-600">Volver a iniciar sesión</Link>
  if (sent) {
    return (
      <AuthLayout title="Revisá tu correo">
        <div className="space-y-4">
          <p className="text-sm text-slate-600">
            Si hay una cuenta con <span className="font-medium">{email.trim()}</span>, le mandamos un enlace para elegir otra contraseña.
            Vale una hora. Si no llega, mirá en spam o pedilo de nuevo en 5 minutos.
          </p>
          {toLogin}
        </div>
      </AuthLayout>
    )
  }
  return (
    <AuthLayout title="Olvidé mi contraseña">
      <form onSubmit={onSubmit} className="space-y-4" noValidate>
        <p className="text-sm text-slate-600">Escribí tu correo y te mandamos un enlace para elegir una contraseña nueva.</p>
        {error && <Alert>{error}</Alert>}
        <Field label="Correo electrónico" name="email" type="email" autoComplete="email" autoFocus
               value={email} onChange={(e) => setEmail(e.target.value)} />
        <Button type="submit" disabled={busy || !email.trim()} className="w-full">{busy ? 'Enviando…' : 'Mandarme el enlace'}</Button>
        {toLogin}
      </form>
    </AuthLayout>
  )
}
