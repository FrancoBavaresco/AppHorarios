import { useState } from 'react'
import { Link } from 'react-router-dom'
import { useAuth } from '../hooks/useAuth'
import { api, ApiError } from '../services/api'
import { InfoNote } from './ui'

/** Recuerda confirmar el correo de la cuenta y permite pedir otro enlace. */
export default function VerifyEmailNote() {
  const { me } = useAuth()
  const [result, setResult] = useState<string | null>(null)
  if (!me?.verifyEmail) return null

  async function resend() {
    try {
      const { sent } = await api<{ sent: boolean }>('/account/verify-email', { method: 'POST' })
      setResult(sent ? 'Te mandamos otro enlace: vale el último que te llegó.'
        : 'Ya te mandamos uno hace poco. Buscalo también en correo no deseado; si no aparece, probá más tarde.')
    } catch (err) {
      setResult(err instanceof ApiError ? err.message : 'No se pudo conectar con el servidor.')
    }
  }

  return (
    <div className="mb-4">
      <InfoNote action={result ? undefined : 'Mandar otro enlace'} onAction={resend}>
        {result ?? <>
          Confirmá tu correo con el enlace que te mandamos a <strong className="break-all">{me.email}</strong>.{' '}
          {me.role === 'OWNER' ? 'Hasta entonces, las invitaciones a tu personal no salen por correo.' : 'Hasta entonces, los avisos no te llegan por correo.'}{' '}
          ¿Está mal escrito? <Link to="/account" className="link">Corregilo</Link>.
        </>}
      </InfoNote>
    </div>
  )
}
