import { useEffect, useState, type FormEvent } from 'react'
import { Link, useParams } from 'react-router-dom'
import { Alert, Button, Field } from '../../components/ui'
import AuthLayout from '../../layouts/AuthLayout'
import { api, ApiError } from '../../services/api'

/** Elegir una contraseña nueva desde el enlace de un solo uso que llega por correo (lo pide la persona o el soporte). */
export default function ResetPasswordPage() {
  const token = encodeURIComponent(useParams().token ?? '')
  const [info, setInfo] = useState<{ email: string; firstName: string } | null>(null)
  const [loadError, setLoadError] = useState<string | null>(null)
  const [password, setPassword] = useState('')
  const [confirm, setConfirm] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const [done, setDone] = useState(false)

  useEffect(() => {
    api<{ email: string; firstName: string }>(`/auth/password-reset/${token}`).then(setInfo)
      .catch((err) => setLoadError(err instanceof ApiError ? err.message : 'No se pudo conectar con el servidor.'))
  }, [token])

  async function onSubmit(e: FormEvent) {
    e.preventDefault()
    setError(null)
    if (password.length < 8) return setError('La contraseña debe tener al menos 8 caracteres.')
    if (password !== confirm) return setError('Las contraseñas no coinciden.')
    setBusy(true)
    try {
      await api<void>(`/auth/password-reset/${token}`, { method: 'POST', body: JSON.stringify({ password }) })
      setDone(true)
    } catch (err) {
      setError(err instanceof ApiError ? err.fieldErrors.password ?? err.message : 'No se pudo conectar con el servidor.')
    } finally {
      setBusy(false)
    }
  }

  const toLogin = <Link to="/login" className="block text-center text-sm font-medium text-indigo-600">Ir a iniciar sesión</Link>
  if (done) {
    return (
      <AuthLayout title="Contraseña actualizada">
        <div className="space-y-4">
          <p className="text-sm text-slate-600">Listo, ya podés entrar con tu contraseña nueva.</p>
          {toLogin}
        </div>
      </AuthLayout>
    )
  }
  if (loadError) return <AuthLayout title="Restablecer contraseña"><div className="space-y-4"><Alert>{loadError}</Alert>{toLogin}</div></AuthLayout>
  if (!info) return <AuthLayout title="Restablecer contraseña"><p className="text-slate-500">Cargando…</p></AuthLayout>

  return (
    <AuthLayout title="Elegí una contraseña nueva">
      <form onSubmit={onSubmit} className="space-y-4" noValidate>
        <p className="text-sm text-slate-600">
          Hola {info.firstName}, elegí la contraseña nueva para <span className="font-medium">{info.email}</span>.
        </p>
        {error && <Alert>{error}</Alert>}
        <Field label="Contraseña nueva" name="password" type="password" autoComplete="new-password"
               value={password} onChange={(e) => setPassword(e.target.value)} />
        <Field label="Repetir contraseña" name="confirm" type="password" autoComplete="new-password"
               value={confirm} onChange={(e) => setConfirm(e.target.value)} />
        <Button type="submit" disabled={busy} className="w-full">{busy ? 'Guardando…' : 'Guardar contraseña'}</Button>
      </form>
    </AuthLayout>
  )
}
