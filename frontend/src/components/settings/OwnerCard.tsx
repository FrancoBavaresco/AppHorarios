import { useEffect, useState, type FormEvent } from 'react'
import { Link } from 'react-router-dom'
import { useAuth } from '../../hooks/useAuth'
import { api, ApiError } from '../../services/api'
import { employeesApi } from '../../services/employees'
import type { TokenResponse } from '../../types/auth'
import type { Employee } from '../../types/employee'
import { fullName } from '../../utils/format'
import { confirmAction } from '../confirm'
import { Alert, Button, Card, Field, InfoNote, Notice, SelectField } from '../ui'

/** «Dueño de la empresa» en Empresa: el dueño le pasa su rol a un encargado, confirmando con su contraseña. */
export default function OwnerCard() {
  const { me, adopt } = useAuth()
  const isOwner = me?.role === 'OWNER'
  const [managers, setManagers] = useState<Employee[] | null>(null)
  const [target, setTarget] = useState('')
  const [password, setPassword] = useState('')
  const [errors, setErrors] = useState<{ target?: string; password?: string }>({})
  const [error, setError] = useState<string | null>(null)
  const [done, setDone] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  useEffect(() => {
    if (!isOwner) return
    employeesApi.list()
      .then((l) => setManagers(l.filter((e) => e.role === 'MANAGER' && e.status === 'ACTIVE')))
      .catch(() => setError('No se pudo cargar la lista de encargados.'))
  }, [isOwner])

  async function submit(e: FormEvent) {
    e.preventDefault()
    setError(null)
    const chosen = managers?.find((m) => m.id === Number(target))
    const bad = {
      target: chosen ? undefined : 'Elegí un encargado',
      password: password ? undefined : 'Escribí tu contraseña',
    }
    setErrors(bad)
    if (!chosen || bad.password) return
    const name = fullName(chosen)
    if (!(await confirmAction({
      title: `¿Pasarle el rol de dueño a ${name}?`,
      text: 'Vos vas a quedar como encargado. No lo podés deshacer: solo el nuevo dueño puede devolverte el rol, y también va a poder darte de baja.',
      action: 'Pasar el rol',
    }))) return
    setBusy(true)
    try {
      const session = await api<TokenResponse>('/account/transfer-ownership', {
        method: 'POST', body: JSON.stringify({ membershipId: chosen.id, password }),
      })
      setDone(name)
      adopt(session)
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'No se pudo conectar con el servidor.')
    } finally {
      setPassword('')
      setBusy(false)
    }
  }

  // Recién hecho el traspaso ya no es dueño, pero tiene que ver el resultado
  if (!isOwner && !done) return null
  return (
    <Card className="max-w-2xl">
      <h2 className="text-lg font-semibold">Dueño de la empresa</h2>
      <div className="mt-3 space-y-4">
        {done ? <Notice ok>{done} es el nuevo dueño. Vos quedaste como encargado.</Notice> : (
          <>
            <p className="text-sm text-slate-600">
              Hoy sos vos. Si vendés la empresa o la va a llevar otra persona, le podés pasar el rol a un encargado; vos quedás como encargado.
            </p>
            {error && <Alert>{error}</Alert>}
            {managers?.length === 0 && (
              <InfoNote>
                Todavía no hay a quién pasárselo: tiene que ser un encargado activo que ya haya aceptado la invitación. El rol de encargado se da
                en <Link to="/employees" className="font-medium link">Empleados</Link>, al editar a la persona.
              </InfoNote>
            )}
            {!!managers?.length && (
              <form onSubmit={submit} className="space-y-4" noValidate>
                <div className="grid gap-4 sm:grid-cols-2">
                  <SelectField label="Nuevo dueño" name="newOwner" value={target} onChange={(e) => setTarget(e.target.value)} error={errors.target}>
                    <option value="">Elegí un encargado</option>
                    {managers.map((m) => <option key={m.id} value={m.id}>{fullName(m)}</option>)}
                  </SelectField>
                  <Field label="Tu contraseña" name="ownerPassword" type="password" autoComplete="current-password" value={password}
                         onChange={(e) => setPassword(e.target.value)} error={errors.password} />
                </div>
                <Button type="submit" disabled={busy}>{busy ? 'Pasando el rol…' : 'Pasar el rol de dueño'}</Button>
              </form>
            )}
          </>
        )}
      </div>
    </Card>
  )
}
