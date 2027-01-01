import { useState } from 'react'
import { absencesApi } from '../../services/absences'
import { ApiError } from '../../services/api'
import { ABSENCE_KINDS, type Absence, type AbsenceStatus } from '../../types/absence'
import { formatDate, formatDateTime } from '../../utils/format'
import { confirmAction } from '../confirm'
import { Alert } from '../ui'
import AbsenceDialog from './AbsenceDialog'
import { savingOverVacation } from './overVacation'

const STATUS: Record<AbsenceStatus, { label: string; cls: string }> = {
  REPORTED: { label: 'Sin confirmar', cls: 'bg-amber-50 text-amber-800 ring-amber-200' },
  CONFIRMED: { label: 'Confirmada', cls: 'bg-absence text-absence-text ring-absence-bar/40' },
  REJECTED: { label: 'No aceptada', cls: 'bg-red-50 text-red-700 ring-red-200' },
  CANCELLED: { label: 'Anulada', cls: 'bg-slate-100 text-slate-500 ring-slate-200' },
}

export const absenceDays = (a: { startsOn: string; endsOn: string }) =>
  a.startsOn === a.endsOn ? `El ${formatDate(a.startsOn)}` : `Del ${formatDate(a.startsOn)} al ${formatDate(a.endsOn)}`

/** Una falta o licencia. El encargado confirma, corrige o anula; el empleado retira lo que no se confirmó. */
export default function AbsenceItem({ a, manager, onChange }: { a: Absence; manager: boolean; onChange: () => void }) {
  const [comment, setComment] = useState('')
  const [freeShifts, setFreeShifts] = useState(true)
  const [editing, setEditing] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const st = STATUS[a.status]
  const reported = a.status === 'REPORTED'
  const one = a.shiftsInRange === 1

  async function run(action: () => Promise<unknown>) {
    setBusy(true)
    setError(null)
    try {
      await action()
      onChange()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'No se pudo conectar con el servidor.')
    } finally {
      setBusy(false)
    }
  }

  async function cancel() {
    const ok = await confirmAction(manager
      ? { title: '¿Anular esta ausencia?', text: 'Se le avisa a la persona. Los turnos que quedaron vacantes no vuelven solos.', action: 'Anular ausencia' }
      : { title: '¿Retirar el aviso?', text: 'Tu encargado va a contar con que vas a trabajar.', action: 'Retirar aviso' })
    if (ok) run(() => absencesApi.cancel(a.id))
  }

  return (
    <li className="rounded-xl border border-slate-200 bg-surface p-4">
      <div className="flex flex-wrap items-start gap-x-4 gap-y-2">
        <div className="min-w-0 flex-1">
          {manager && <p className="font-semibold">{a.employeeName}{a.branchName && <span className="font-normal text-slate-500"> · {a.branchName}</span>}</p>}
          <p className={manager ? 'text-slate-700' : 'font-semibold'}>{absenceDays(a)}{a.days > 1 && ` · ${a.days} días`}</p>
          <p className="text-sm text-slate-600">{ABSENCE_KINDS[a.kind]}{a.note && ` · «${a.note}»`}</p>
          {a.reviewComment && <p className="mt-1 text-sm text-slate-600"><span className="font-medium">{a.reviewedByName ?? 'Encargado'}:</span> «{a.reviewComment}»</p>}
          <p className="text-xs text-slate-500">Cargada el {formatDateTime(a.createdAt)}</p>
        </div>
        <span className={`rounded-full px-2.5 py-0.5 text-xs font-semibold ring-1 ${st.cls}`}>{st.label}</span>
      </div>

      {manager && a.shiftsInRange > 0 && (
        <div className="mt-3 rounded-lg border border-amber-200 bg-amber-50 px-3 py-2 text-sm text-amber-800">
          <p>{a.employeeName.split(' ')[0]} tiene {one ? 'un turno' : `${a.shiftsInRange} turnos`} sin cubrir {a.days === 1 ? 'ese día' : 'esos días'}.</p>
          {reported ? (
            <label className="mt-1 flex items-center gap-2 font-medium max-sm:min-h-11">
              <input type="checkbox" checked={freeShifts} onChange={(e) => setFreeShifts(e.target.checked)} className="h-4 w-4 shrink-0" />
              Al confirmar, {one ? 'dejarlo vacante' : 'dejarlos vacantes'}
            </label>
          ) : (
            <button type="button" disabled={busy} onClick={() => run(() => absencesApi.freeShifts(a.id))}
                    className="mt-2 rounded-md border border-amber-200 bg-surface px-3 py-1.5 font-semibold max-sm:min-h-11 disabled:opacity-50">
              {one ? 'Dejarlo vacante' : 'Dejarlos vacantes'}
            </button>
          )}
        </div>
      )}
      {error && <div className="mt-3"><Alert>{error}</Alert></div>}

      {manager && reported && (
        <div className="mt-3 flex flex-wrap items-center gap-2">
          <input value={comment} onChange={(e) => setComment(e.target.value)} maxLength={500} placeholder="Comentario (opcional)" aria-label="Comentario (opcional)"
                 className="min-w-48 flex-1 rounded-lg border border-slate-300 bg-surface px-3 py-2 text-sm max-sm:min-h-11" />
          <button type="button" disabled={busy} onClick={() => run(() => savingOverVacation((over) => absencesApi.confirm(a.id, comment, freeShifts && a.shiftsInRange > 0, over)))}
                  className="rounded-lg bg-indigo-600 px-4 py-2 text-sm font-semibold text-white hover:bg-indigo-700 disabled:opacity-50 max-sm:min-h-11">Confirmar</button>
          <button type="button" disabled={busy} onClick={() => run(() => absencesApi.reject(a.id, comment))}
                  className="rounded-lg border border-slate-300 px-4 py-2 text-sm font-semibold text-red-700 hover:bg-red-50 disabled:opacity-50 max-sm:min-h-11">No aceptar</button>
        </div>
      )}
      {((manager && a.status === 'CONFIRMED') || (!manager && reported)) && (
        <div className="mt-3 flex gap-4 text-sm font-medium">
          {manager && <button type="button" onClick={() => setEditing(true)} className="link">Corregir</button>}
          <button type="button" disabled={busy} onClick={cancel} className="text-red-700 hover:underline disabled:opacity-50 max-sm:min-h-11">{manager ? 'Anular' : 'Retirar aviso'}</button>
        </div>
      )}
      {editing && <AbsenceDialog absence={a} onDone={onChange} onClose={() => setEditing(false)} />}
    </li>
  )
}
