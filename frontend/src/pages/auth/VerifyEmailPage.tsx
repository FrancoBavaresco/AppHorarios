import { useState } from 'react'
import { useParams } from 'react-router-dom'
import { Alert, Button } from '../../components/ui'
import AuthLayout from '../../layouts/AuthLayout'
import { api, ApiError } from '../../services/api'

/** Confirmar el correo desde el enlace recibido. Con un botón: los filtros de correo que abren enlaces no lo confirman. */
export default function VerifyEmailPage() {
  const token = encodeURIComponent(useParams().token ?? '')
  const [state, setState] = useState<'ask' | 'busy' | 'done'>('ask')
  const [error, setError] = useState<string | null>(null)

  async function confirm() {
    setError(null)
    setState('busy')
    try {
      await api<void>(`/auth/verify-email/${token}`, { method: 'POST' })
      setState('done')
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'No se pudo conectar con el servidor.')
      setState('ask')
    }
  }

  // Recarga completa: si hay una sesión abierta, así se entera de que el correo ya está confirmado
  const open = <a href="/" className="link block text-center text-sm">Ir a Shift Manager</a>
  return state === 'done' ? (
    <AuthLayout title="Correo confirmado">
      <div className="space-y-4">
        <p className="text-sm text-slate-600">Listo, ya podés recibir avisos de Shift Manager en este correo.</p>
        {open}
      </div>
    </AuthLayout>
  ) : (
    <AuthLayout title="Confirmá tu correo">
      <div className="space-y-4">
        {error && <Alert>{error}</Alert>}
        <p className="text-sm text-slate-600">Confirmalo solo si vos creaste la cuenta de Shift Manager. Si no fuiste vos, cerrá esta página.</p>
        <Button onClick={confirm} disabled={state === 'busy'} className="w-full">{state === 'busy' ? 'Confirmando…' : 'Confirmar mi correo'}</Button>
        {error && open}
      </div>
    </AuthLayout>
  )
}
