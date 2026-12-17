import { useEffect, useMemo, useState } from 'react'
import { ApiError } from '../../services/api'
import { calendarApi, swapsApi } from '../../services/calendar'
import type { CalendarShift } from '../../types/calendar'
import { hhmm, lastDayOfMonth, shortDate, weekdayShort } from '../../utils/dates'
import { Alert, Button, Modal, SelectField } from '../ui'

interface Props {
  /** Turno elegido primero: uno propio (busca uno ajeno) o uno de un compañero (busca uno propio). */
  fixed: CalendarShift
  onDone: () => void
  onClose: () => void
}

const describe = (s: CalendarShift) =>
  `${weekdayShort(s.workDate)} ${shortDate(s.workDate)} · ${s.dayOff ? 'Franco' : `${hhmm(s.startTime)}–${hhmm(s.endTime)}${s.overnight ? ' (+1)' : ''}`}`

/** RF-06, pasos 1 a 3: elegir el turno propio y el del compañero, y enviar la solicitud. */
export default function SwapRequestDialog({ fixed, onDone, onClose }: Props) {
  const [candidates, setCandidates] = useState<CalendarShift[] | null>(null)
  const [person, setPerson] = useState<number | ''>('')
  const [picked, setPicked] = useState<number | null>(null)
  const [message, setMessage] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const [sent, setSent] = useState(false)

  useEffect(() => {
    const [y, m] = fixed.workDate.split('-').map(Number)
    calendarApi.view({ from: `${fixed.workDate.slice(0, 8)}01`, to: lastDayOfMonth(y, m), mine: fixed.mine ? undefined : true })
      .then((v) => setCandidates(v.shifts.filter((s) =>
        s.swappable && s.id !== fixed.id && (fixed.mine ? !s.mine : s.mine) && !(s.dayOff && fixed.dayOff))))
      .catch(() => setCandidates([]))
  }, [fixed])

  const people = useMemo(() => {
    const map = new Map<number, string>()
    candidates?.forEach((s) => map.set(s.membershipId, s.employeeName))
    return [...map.entries()].sort((a, b) => a[1].localeCompare(b[1]))
  }, [candidates])
  const visible = (candidates ?? []).filter((s) => person === '' || s.membershipId === person)

  async function send() {
    if (picked == null) return
    setBusy(true)
    setError(null)
    try {
      const [mine, theirs] = fixed.mine ? [fixed.id, picked] : [picked, fixed.id]
      await swapsApi.request(mine, theirs, message.trim())
      setSent(true)
      onDone()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'No se pudo conectar con el servidor.')
    } finally {
      setBusy(false)
    }
  }

  return (
    <Modal title="Proponer intercambio" onClose={onClose}>
      {sent ? (
        <div className="space-y-3 text-sm">
          <p>Solicitud enviada. {fixed.mine ? 'Tu compañero' : fixed.employeeName} recibió una notificación; si acepta, pasa al encargado para su aprobación.</p>
          <Button onClick={onClose}>Listo</Button>
        </div>
      ) : (
        <div className="space-y-4 text-sm">
          {error && <Alert>{error}</Alert>}
          <div className="rounded-lg border border-slate-200 bg-slate-50 px-3 py-2">
            <p className="text-xs text-slate-500">{fixed.mine ? 'Tu turno' : `Turno de ${fixed.employeeName}`}</p>
            <p className="font-medium">{describe(fixed)} <span className="font-normal text-slate-500">· {fixed.branchName}</span></p>
          </div>
          <p className="font-medium">{fixed.mine ? 'Elegí el turno de un compañero' : 'Elegí cuál de tus turnos ofrecés'}</p>
          {!candidates ? <p className="text-slate-500">Cargando…</p> : candidates.length === 0 ? (
            <p className="text-slate-500">No hay turnos disponibles para intercambiar este mes (deben estar publicados, ser futuros y no haber cambiado).</p>
          ) : (
            <>
              {fixed.mine && people.length > 1 && (
                <SelectField label="Compañero" name="person" value={person} onChange={(e) => { setPerson(e.target.value ? Number(e.target.value) : ''); setPicked(null) }}>
                  <option value="">Todos</option>
                  {people.map(([id, name]) => <option key={id} value={id}>{name}</option>)}
                </SelectField>
              )}
              <ul className="max-h-60 space-y-1 overflow-y-auto" role="radiogroup" aria-label="Turno a intercambiar">
                {visible.map((s) => (
                  <li key={s.id}>
                    <label className={`flex cursor-pointer items-center gap-3 rounded-lg border px-3 py-2 ${picked === s.id ? 'border-indigo-500 bg-indigo-50' : 'border-slate-200 hover:bg-slate-50'}`}>
                      <input type="radio" name="pick" checked={picked === s.id} onChange={() => setPicked(s.id)} />
                      <span>
                        <span className="block font-medium">{describe(s)}</span>
                        <span className="block text-xs text-slate-500">{fixed.mine ? `${s.employeeName} · ` : ''}{s.branchName}</span>
                      </span>
                    </label>
                  </li>
                ))}
              </ul>
            </>
          )}
          <div className="space-y-1">
            <label htmlFor="swap-message" className="block font-medium text-slate-700">Mensaje (opcional)</label>
            <textarea id="swap-message" rows={2} maxLength={500} value={message} onChange={(e) => setMessage(e.target.value)}
                      className="block w-full rounded-lg border border-slate-300 px-3 py-2" />
          </div>
          <Button onClick={send} disabled={busy || picked == null}>{busy ? 'Enviando…' : 'Enviar solicitud'}</Button>
        </div>
      )}
    </Modal>
  )
}
