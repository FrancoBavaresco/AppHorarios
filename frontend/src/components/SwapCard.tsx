import { useState } from 'react'
import { ApiError } from '../services/api'
import { confirmAction } from './confirm'
import { swapsApi } from '../services/calendar'
import type { Swap, SwapShift, SwapStatus } from '../types/calendar'
import { shortDate, timeRange, weekdayShort } from '../utils/dates'
import { formatDateTime } from '../utils/format'
import { Alert } from './ui'

export const swapStatus: Record<SwapStatus, { label: string; cls: string }> = {
  PENDING_PEER: { label: 'Esperando al compañero', cls: 'bg-amber-50 text-amber-800 ring-amber-200' },
  PENDING_MANAGER: { label: 'Esperando al encargado', cls: 'bg-sky-50 text-sky-800 ring-sky-200' },
  APPROVED: { label: 'Aprobado', cls: 'bg-green-50 text-green-700 ring-green-200' },
  PEER_REJECTED: { label: 'Rechazado por el compañero', cls: 'bg-slate-100 text-slate-600 ring-slate-200' },
  MANAGER_REJECTED: { label: 'Rechazado por el encargado', cls: 'bg-red-50 text-red-700 ring-red-200' },
  CANCELLED: { label: 'Cancelado', cls: 'bg-slate-100 text-slate-500 ring-slate-200' },
  INVALIDATED: { label: 'Sin efecto', cls: 'bg-slate-100 text-slate-500 ring-slate-200' },
}

function ShiftBox({ who, s }: { who: string; s: SwapShift }) {
  return (
    <div className="min-w-0 flex-1 rounded-lg border-l-4 bg-slate-50 px-3 py-2"
         style={{ borderColor: s.dayOff ? '#94a3b8' : s.shiftTypeColor ?? '#64748b' }}>
      <p className="truncate text-xs text-slate-500">{who}</p>
      <p className="font-medium">{weekdayShort(s.workDate)} {shortDate(s.workDate)}</p>
      <p className="text-sm">{s.dayOff ? 'Franco' : timeRange(s)}
        {s.shiftTypeName && !s.dayOff && <span className="text-slate-500"> · {s.shiftTypeName}</span>}</p>
      <p className="truncate text-xs text-slate-500">{s.branchName}</p>
    </div>
  )
}

/** Una solicitud de intercambio con las acciones que le corresponden a quien la mira. */
export default function SwapCard({ swap: w, onChange }: { swap: Swap; onChange: () => void }) {
  const [comment, setComment] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const st = swapStatus[w.status]

  async function run(action: () => Promise<unknown>) {
    setBusy(true)
    setError(null)
    try {
      await action()
      onChange()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'No se pudo conectar con el servidor.')
      onChange()
    } finally {
      setBusy(false)
    }
  }

  const btn = 'rounded-lg px-3 py-1.5 text-sm font-medium disabled:opacity-50 max-sm:min-h-11'
  return (
    <div className="space-y-3 rounded-xl border border-slate-200 bg-surface p-4 shadow-sm">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <p className="text-sm"><span className="font-semibold">{w.requesterName}</span> ↔ <span className="font-semibold">{w.targetName}</span></p>
        <span className={`rounded-full px-2 py-0.5 text-xs font-medium ring-1 ${st.cls}`}>{st.label}</span>
      </div>
      <div className="flex items-stretch gap-2">
        <ShiftBox who={`Turno de ${w.requesterName}${w.status === 'APPROVED' ? ' (antes del cambio)' : ''}`} s={w.requesterShift} />
        <span className="self-center text-slate-400" aria-hidden="true">⇄</span>
        <ShiftBox who={`Turno de ${w.targetName}${w.status === 'APPROVED' ? ' (antes del cambio)' : ''}`} s={w.targetShift} />
      </div>
      {w.message && <p className="text-sm text-slate-600">«{w.message}»</p>}
      {w.managerComment && <p className="text-sm text-slate-600"><span className="font-medium">{w.managerName ?? 'Encargado'}:</span> «{w.managerComment}»</p>}
      <p className="text-xs text-slate-500">
        Pedido {formatDateTime(w.createdAt)}
        {w.managerRespondedAt && ` · resuelto ${formatDateTime(w.managerRespondedAt)}${w.managerName ? ` por ${w.managerName}` : ''}`}
      </p>
      {error && <Alert>{error}</Alert>}
      {(w.canAccept || w.canCancel || w.canDecide) && (
        <div className="flex flex-wrap items-center gap-2 border-t border-slate-100 pt-3">
          {w.canAccept && <>
            <button disabled={busy} onClick={() => run(() => swapsApi.accept(w.id))} className={`${btn} bg-indigo-600 text-white hover:bg-indigo-500`}>Aceptar</button>
            <button disabled={busy} onClick={() => run(() => swapsApi.reject(w.id))} className={`${btn} border border-slate-300 bg-surface hover:bg-slate-50`}>Rechazar</button>
          </>}
          {w.canDecide && <>
            <input value={comment} onChange={(e) => setComment(e.target.value)} maxLength={500} placeholder="Comentario (opcional)"
                   aria-label="Comentario para los empleados" className="min-w-48 flex-1 rounded-lg border border-slate-300 px-3 py-1.5 text-sm" />
            <button disabled={busy} onClick={() => run(() => swapsApi.approve(w.id, comment))} className={`${btn} bg-green-600 text-white hover:bg-green-500`}>Aprobar</button>
            <button disabled={busy} onClick={() => run(() => swapsApi.decline(w.id, comment))} className={`${btn} border border-red-300 bg-surface text-red-700 hover:bg-red-50`}>Rechazar</button>
          </>}
          {w.canCancel && (
            <button disabled={busy} onClick={async () => { if (await confirmAction({ title: '¿Cancelar la solicitud?', text: 'Cada uno se queda con su turno.', action: 'Cancelar solicitud' })) run(() => swapsApi.cancel(w.id)) }}
                    className={`${btn} text-slate-500 hover:text-slate-900`}>Cancelar solicitud</button>
          )}
        </div>
      )}
    </div>
  )
}
