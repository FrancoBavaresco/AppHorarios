import { useState } from 'react'
import { ApiError } from '../../services/api'
import { confirmAction } from '../confirm'
import { overtimeApi } from '../../services/hours'
import type { Overtime, OvertimeStatus } from '../../types/hours'
import { hhmm, shortDate, weekdayShort } from '../../utils/dates'
import { formatDateTime } from '../../utils/format'
import { Alert } from '../ui'

export const overtimeStatus: Record<OvertimeStatus, { label: string; cls: string }> = {
  PENDING: { label: 'Pendiente', cls: 'bg-amber-50 text-amber-800 ring-amber-200' },
  APPROVED: { label: 'Aprobada', cls: 'bg-green-50 text-green-700 ring-green-200' },
  REJECTED: { label: 'Rechazada', cls: 'bg-red-50 text-red-700 ring-red-200' },
  CANCELLED: { label: 'Cancelada', cls: 'bg-slate-100 text-slate-500 ring-slate-200' },
}

function Item({ o, showName, onChange }: { o: Overtime; showName: boolean; onChange: () => void }) {
  const [comment, setComment] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const st = overtimeStatus[o.status]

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

  const btn = 'rounded-lg px-3 py-1.5 text-sm font-medium disabled:opacity-50 max-sm:min-h-11'
  return (
    <li className="space-y-2 px-4 py-3">
      <div className="flex flex-wrap items-start justify-between gap-2">
        <div className="text-sm">
          {showName && <p className="font-semibold">{o.employeeName}</p>}
          <p>
            <span className="font-medium">{weekdayShort(o.workDate)} {shortDate(o.workDate)}</span>
            {' · '}{hhmm(o.startTime)}–{hhmm(o.endTime)}{o.overnight && ' (+1)'}
            {' · '}<span className="font-semibold tabular-nums">{o.hours} h</span>
            {o.branchName && <span className="text-slate-500"> · {o.branchName}</span>}
          </p>
          {o.reason && <p className="text-slate-600">«{o.reason}»</p>}
          <p className="text-sm text-slate-600">
            {o.source === 'MANAGER_ENTRY' ? `Cargada por ${o.createdByName ?? 'el encargado'}` : `Pedida ${formatDateTime(o.createdAt)}`}
            {o.reviewedAt && o.source !== 'MANAGER_ENTRY' && ` · resuelta por ${o.reviewedByName ?? 'el encargado'} ${formatDateTime(o.reviewedAt)}`}
          </p>
          {o.reviewComment && <p className="text-xs text-slate-600">Comentario: «{o.reviewComment}»</p>}
        </div>
        <span className={`rounded-full px-2 py-0.5 text-xs font-medium ring-1 ${st.cls}`}>{st.label}</span>
      </div>
      {error && <Alert>{error}</Alert>}
      {(o.canReview || o.canCancel) && (
        <div className="flex flex-wrap items-center gap-2">
          {o.canReview && <>
            <input value={comment} onChange={(e) => setComment(e.target.value)} maxLength={500} placeholder="Comentario (opcional)"
                   aria-label="Comentario para el empleado" className="min-w-40 flex-1 rounded-lg border border-slate-300 px-3 py-1.5 text-sm" />
            <button disabled={busy} onClick={() => run(() => overtimeApi.approve(o.id, comment))} className={`${btn} bg-green-600 text-white hover:bg-green-500`}>Aprobar</button>
            <button disabled={busy} onClick={() => run(() => overtimeApi.reject(o.id, comment))} className={`${btn} border border-red-300 bg-surface text-red-700 hover:bg-red-50`}>Rechazar</button>
          </>}
          {o.canCancel && (
            <button disabled={busy} className={`${btn} text-slate-500 hover:text-slate-900`}
                    onClick={async () => { if (await confirmAction(o.status === 'APPROVED'
                      ? { title: '¿Anular estas horas extras?', text: 'Ya estaban aprobadas: dejan de sumar en las estadísticas.', action: 'Anular horas' }
                      : { title: '¿Cancelar el pedido?', action: 'Cancelar pedido' })) run(() => overtimeApi.cancel(o.id)) }}>
              {o.status === 'APPROVED' ? 'Anular' : 'Cancelar'}
            </button>
          )}
        </div>
      )}
    </li>
  )
}

export default function OvertimeList({ items, showName = false, empty, onChange }: {
  items: Overtime[]; showName?: boolean; empty: string; onChange: () => void
}) {
  if (items.length === 0) return <p className="text-sm text-slate-500">{empty}</p>
  return (
    <ul className="divide-y divide-slate-100 rounded-xl border border-slate-200 bg-surface">
      {items.map((o) => <Item key={o.id} o={o} showName={showName} onChange={onChange} />)}
    </ul>
  )
}
