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
    if (!info?.existingAccount && password.length < 8) return setError('La contraseña debe tener al menos 8 caracteres.')
    if (!info?.existingAccount && password !== confirm) return setError('Las contraseñas no coinciden.')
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

  const existing = info.existingAccount
  return (
    <AuthLayout title={`Bienvenido/a a ${info.companyName}`}>
      <form onSubmit={onSubmit} className="space-y-4" noValidate>
        <p className="text-sm text-slate-600">
          {existing
            ? <>Hola {info.firstName}, ya hay una cuenta con <span className="font-medium">{info.email}</span>. Escribí su contraseña para sumarte a {info.companyName}.</>
            : <>Hola {info.firstName}, creá tu contraseña para ingresar con <span className="font-medium">{info.email}</span>.</>}
        </p>
        {error && <Alert>{error}</Alert>}
        {/* Para que el administrador de contraseñas del navegador use este correo */}
        <input type="email" name="username" autoComplete="username" value={info.email} readOnly hidden />
        <Field label="Contraseña" name="password" type="password" maxLength={72} autoComplete={existing ? 'current-password' : 'new-password'}
               value={password} onChange={(e) => setPassword(e.target.value)} />
        {!existing && (
          <Field label="Repetir contraseña" name="confirm" type="password" autoComplete="new-password" maxLength={72}
                 value={confirm} onChange={(e) => setConfirm(e.target.value)} />
        )}
        <Button type="submit" disabled={busy || !password} className="w-full">
          {busy ? 'Un momento…' : existing ? 'Aceptar e ingresar' : 'Crear cuenta e ingresar'}
        </Button>
        {existing && (
          <p className="text-xs text-slate-500">
            Si no la recordás o no creaste esa cuenta, avisale a tu encargado: soporte puede mandar a tu correo un enlace para restablecerla.
          </p>
        )}
      </form>
    </AuthLayout>
  )
}
