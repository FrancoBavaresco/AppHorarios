import { useState } from 'react'
import { ApiError } from '../../services/api'
import { vacationsApi } from '../../services/vacations'
import type { Vacation, VacationStatus } from '../../types/vacation'
import { formatDate, formatDateTime } from '../../utils/format'
import { Alert } from '../ui'

export const vacationStatus: Record<VacationStatus, { label: string; cls: string }> = {
  PENDING: { label: 'Pendiente', cls: 'bg-amber-50 text-amber-800 ring-amber-200' },
  APPROVED: { label: 'Aprobadas', cls: 'bg-vacation text-vacation-text ring-vacation-bar/40' },
  REJECTED: { label: 'Rechazado', cls: 'bg-red-50 text-red-700 ring-red-200' },
  CANCELLED: { label: 'Cancelado', cls: 'bg-slate-100 text-slate-500 ring-slate-200' },
}

/** Un pedido de vacaciones. El encargado aprueba o rechaza (con comentario) y puede anular; el empleado cancela lo pendiente. */
export default function VacationItem({ v, manager, onChange }: { v: Vacation; manager: boolean; onChange: () => void }) {
  const [comment, setComment] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const [freeShifts, setFreeShifts] = useState(true)
  const [confirmCancel, setConfirmCancel] = useState(false)
  const st = vacationStatus[v.status]
  const open = v.status === 'PENDING' || v.status === 'APPROVED'
  const canCancel = manager ? open : v.status === 'PENDING'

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

  return (
    <li className="rounded-xl border border-slate-200 bg-surface p-4">
      <div className="flex flex-wrap items-start gap-x-4 gap-y-2">
        <div className={`flex h-14 w-14 shrink-0 flex-col items-center justify-center rounded-lg ${v.status === 'APPROVED' ? 'bg-vacation text-vacation-text' : 'bg-slate-100 text-slate-700'}`}>
          <span className="text-xl font-bold leading-none">{v.days}</span>
          <span className="text-[10px] font-semibold uppercase">{v.days === 1 ? 'día' : 'días'}</span>
        </div>
        <div className="min-w-0 flex-1">
          {manager && <p className="font-semibold">{v.employeeName} <span className="font-normal text-slate-500">· {v.branchName}</span></p>}
          <p className={manager ? 'text-slate-700' : 'font-semibold'}>Del {formatDate(v.startsOn)} al {formatDate(v.endsOn)}</p>
          <p className="text-xs text-slate-500">{v.periodName} · pedido el {formatDateTime(v.createdAt)}</p>
          {v.note && <p className="mt-1 text-sm text-slate-600">«{v.note}»</p>}
          {v.reviewComment && <p className="mt-1 text-sm text-slate-600"><span className="font-medium">{v.reviewedByName ?? 'Encargado'}:</span> «{v.reviewComment}»</p>}
        </div>
        <span className={`rounded-full px-2.5 py-0.5 text-xs font-semibold ring-1 ${st.cls}`}>{st.label}</span>
      </div>

      {manager && open && v.shiftsInRange > 0 && (
        <div className="mt-3 rounded-lg border border-amber-200 bg-amber-50 px-3 py-2 text-sm text-amber-800">
          <p>{v.employeeName.split(' ')[0]} {v.status === 'PENDING' ? 'ya' : 'todavía'} tiene {v.shiftsInRange === 1 ? 'un turno' : `${v.shiftsInRange} turnos`} esos días.</p>
          {v.status === 'PENDING' ? (
            <label className="mt-1 flex items-center gap-2 font-medium max-sm:min-h-11">
              <input type="checkbox" checked={freeShifts} onChange={(e) => setFreeShifts(e.target.checked)} className="h-4 w-4 shrink-0" />
              {v.shiftsInRange === 1 ? 'Al aprobar, dejar ese turno vacante' : 'Al aprobar, dejar esos turnos vacantes'}
            </label>
          ) : (
            <button type="button" disabled={busy} onClick={() => run(() => vacationsApi.freeShifts(v.id))}
                    className="mt-2 rounded-md border border-amber-200 bg-surface px-3 py-1.5 font-semibold max-sm:min-h-11 disabled:opacity-50">
              {v.shiftsInRange === 1 ? 'Dejarlo vacante' : 'Dejarlos vacantes'}
            </button>
          )}
        </div>
      )}
      {error && <div className="mt-3"><Alert>{error}</Alert></div>}

      {manager && v.status === 'PENDING' && (
        <div className="mt-3 flex flex-wrap items-center gap-2">
          <input value={comment} onChange={(e) => setComment(e.target.value)} maxLength={500} placeholder="Comentario (opcional)"
                 className="min-w-48 flex-1 rounded-lg border border-slate-300 bg-surface px-3 py-2 text-sm" />
          <button type="button" disabled={busy} onClick={() => run(() => vacationsApi.approve(v.id, comment, freeShifts && v.shiftsInRange > 0))}
                  className="rounded-lg bg-indigo-600 px-4 py-2 text-sm font-semibold text-white hover:bg-indigo-700 disabled:opacity-50">Aprobar</button>
          <button type="button" disabled={busy} onClick={() => run(() => vacationsApi.reject(v.id, comment))}
                  className="rounded-lg border border-slate-300 px-4 py-2 text-sm font-semibold text-red-700 hover:bg-red-50 disabled:opacity-50">Rechazar</button>
        </div>
      )}
      {canCancel && !(manager && v.status === 'PENDING') && (
        <div className="mt-3 flex flex-wrap items-center gap-2 text-sm">
          {confirmCancel ? (
            <>
              <span className="text-slate-600">{manager ? '¿Anular estas vacaciones? Se le avisa a la persona.' : '¿Cancelar el pedido?'}</span>
              <button type="button" disabled={busy} onClick={() => run(() => vacationsApi.cancel(v.id))}
                      className="rounded-md bg-red-600 px-3 py-1.5 font-semibold text-white hover:bg-red-700 max-sm:min-h-11 disabled:opacity-50">Sí, {manager ? 'anular' : 'cancelar'}</button>
              <button type="button" onClick={() => setConfirmCancel(false)} className="px-2 py-1.5 text-slate-600 hover:underline max-sm:min-h-11 max-sm:min-w-11">No</button>
            </>
          ) : (
            <button type="button" onClick={() => setConfirmCancel(true)} className="font-medium text-red-700 hover:underline">
              {manager ? 'Anular' : 'Cancelar pedido'}
            </button>
          )}
        </div>
      )}
    </li>
  )
}
