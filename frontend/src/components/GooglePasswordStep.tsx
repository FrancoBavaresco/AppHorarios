import { useState, type FormEvent } from 'react'
import AuthLayout from '../layouts/AuthLayout'
import type { PasswordNeed } from '../services/api'
import { Alert, Button, Field } from './ui'

/** Lo que falta para terminar de entrar con Google: qué contraseña pedir y con qué credencial reintentar. */
export interface GooglePending extends PasswordNeed { credential: string }

/**
 * Paso que sigue a «Continuar con Google» la primera vez: elegir la contraseña de la cuenta, o escribir la que ya
 * tiene para vincular Google. Es la misma contraseña con la que se entra por correo.
 */
export default function GooglePasswordStep({ pending, busy, error, onSubmit, onCancel }: {
  pending: GooglePending
  busy: boolean
  error: string | null
  onSubmit: (password: string) => void
  onCancel: () => void
}) {
  const [password, setPassword] = useState('')
  const [confirm, setConfirm] = useState('')
  const [invalid, setInvalid] = useState<string | null>(null)
  const create = pending.step === 'CREATE'

  function submit(e: FormEvent) {
    e.preventDefault()
    if (create && password.length < 8) return setInvalid('La contraseña debe tener al menos 8 caracteres.')
    if (create && password !== confirm) return setInvalid('Las contraseñas no coinciden.')
    setInvalid(null)
    onSubmit(password)
  }

  return (
    <AuthLayout title={create ? 'Elegí una contraseña' : 'Confirmá tu contraseña'}>
      <form onSubmit={submit} className="space-y-4" noValidate>
        <p className="text-sm text-slate-600">
          {create
            ? <>Protegé tu cuenta <span className="font-medium">{pending.email}</span> con una contraseña. Después vas a poder entrar con Google o con tu correo y esta contraseña.</>
            : <>Ya hay una cuenta con <span className="font-medium">{pending.email}</span>. Escribí su contraseña para vincular Google; te la pedimos solo esta vez.</>}
        </p>
        {(invalid ?? error) && <Alert>{invalid ?? error}</Alert>}
        {/* Para que el administrador de contraseñas del navegador la guarde con este correo */}
        <input type="email" name="username" autoComplete="username" value={pending.email} readOnly hidden />
        <Field label="Contraseña" name="password" type="password" autoFocus maxLength={72}
               autoComplete={create ? 'new-password' : 'current-password'} value={password} onChange={(e) => setPassword(e.target.value)} />
        {create && (
          <Field label="Repetir contraseña" name="confirm" type="password" autoComplete="new-password" maxLength={72}
                 value={confirm} onChange={(e) => setConfirm(e.target.value)} />
        )}
        <Button type="submit" disabled={busy || !password || (create && !confirm)} className="w-full">
          {busy ? 'Un momento…' : create ? 'Guardar y continuar' : 'Vincular y continuar'}
        </Button>
        <button type="button" onClick={onCancel} className="block w-full text-center text-sm font-medium text-indigo-600 hover:underline">Volver</button>
      </form>
    </AuthLayout>
  )
}
