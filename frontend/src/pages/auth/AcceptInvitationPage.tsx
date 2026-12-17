import { useEffect, useState, type FormEvent } from 'react'
import { Link, useNavigate, useParams } from 'react-router-dom'
import { Alert, Button, Field } from '../../components/ui'
import { useAuth } from '../../hooks/useAuth'
import AuthLayout from '../../layouts/AuthLayout'
import { ApiError } from '../../services/api'
import { invitationsApi } from '../../services/employees'
import type { InvitationInfo } from '../../types/employee'

export default function AcceptInvitationPage() {
  const token = useParams().token ?? ''
  const { adopt } = useAuth()
  const navigate = useNavigate()
  const [info, setInfo] = useState<InvitationInfo | null>(null)
  const [loadError, setLoadError] = useState<string | null>(null)
  const [password, setPassword] = useState('')
  const [confirm, setConfirm] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  useEffect(() => {
    invitationsApi.info(token).then(setInfo)
      .catch((err) => setLoadError(err instanceof ApiError ? err.message : 'No se pudo conectar con el servidor.'))
  }, [token])

  async function onSubmit(e: FormEvent) {
    e.preventDefault()
    setError(null)
    if (password.length < 8) return setError('La contraseña debe tener al menos 8 caracteres.')
    if (password !== confirm) return setError('Las contraseñas no coinciden.')
    setBusy(true)
    try {
      adopt(await invitationsApi.accept(token, password))
      navigate('/', { replace: true })
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'No se pudo conectar con el servidor.')
    } finally {
      setBusy(false)
    }
  }

  if (loadError) {
    return (
      <AuthLayout title="Invitación">
        <div className="space-y-4">
          <Alert>{loadError}</Alert>
          <Link to="/login" className="block text-center text-sm font-medium text-indigo-600">Ir a iniciar sesión</Link>
        </div>
      </AuthLayout>
    )
  }
  if (!info) return <AuthLayout title="Invitación"><p className="text-slate-500">Cargando…</p></AuthLayout>

  return (
    <AuthLayout title={`Bienvenido/a a ${info.companyName}`}>
      <form onSubmit={onSubmit} className="space-y-4" noValidate>
        <p className="text-sm text-slate-600">
          Hola {info.firstName}, creá tu contraseña para ingresar con <span className="font-medium">{info.email}</span>.
        </p>
        {error && <Alert>{error}</Alert>}
        <Field label="Contraseña" name="password" type="password" autoComplete="new-password"
               value={password} onChange={(e) => setPassword(e.target.value)} />
        <Field label="Repetir contraseña" name="confirm" type="password" autoComplete="new-password"
               value={confirm} onChange={(e) => setConfirm(e.target.value)} />
        <Button type="submit" disabled={busy} className="w-full">{busy ? 'Creando cuenta…' : 'Crear cuenta e ingresar'}</Button>
      </form>
    </AuthLayout>
  )
}
