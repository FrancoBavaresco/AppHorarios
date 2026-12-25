import { useEffect, useState } from 'react'
import { calendarApi } from '../../services/calendar'
import type { CalendarShift } from '../../types/calendar'
import { addDays, shortDate, timeRange, todayIso, weekdayShort } from '../../utils/dates'
import { Alert, Modal } from '../ui'
import SwapRequestDialog from './SwapRequestDialog'

/** Primer paso de «Proponer un intercambio» desde Intercambios: elegir un turno propio; después sigue el diálogo de siempre. */
export default function SwapStartDialog({ onDone, onClose }: { onDone: () => void; onClose: () => void }) {
  const [shifts, setShifts] = useState<CalendarShift[] | null>(null)
  const [error, setError] = useState(false)
  const [picked, setPicked] = useState<CalendarShift | null>(null)

  useEffect(() => {
    const today = todayIso()
    calendarApi.view({ from: today, to: addDays(today, 60), mine: true })
      .then((v) => setShifts(v.shifts.filter((s) => s.mine && s.swappable)))
      .catch(() => setError(true))
  }, [])

  if (picked) return <SwapRequestDialog fixed={picked} onDone={onDone} onClose={onClose} />
  return (
    <Modal title="Proponer un intercambio" onClose={onClose}>
      <div className="space-y-3 text-sm">
        {error ? <Alert>No se pudieron cargar tus turnos.</Alert> : !shifts ? <p className="text-slate-500">Cargando…</p> : shifts.length === 0 ? (
          <p className="text-slate-500">No tenés turnos para intercambiar en los próximos 60 días: tienen que estar publicados y no haber cambiado.</p>
        ) : (
          <>
            <p className="font-medium">¿Cuál de tus turnos querés cambiar?</p>
            <ul className="max-h-80 space-y-1 overflow-y-auto">
              {shifts.map((s) => (
                <li key={s.id}>
                  <button type="button" onClick={() => setPicked(s)}
                          className="w-full rounded-lg border border-slate-200 px-3 py-2 text-left hover:border-indigo-300 hover:bg-slate-50">
                    <span className="block font-medium">{weekdayShort(s.workDate)} {shortDate(s.workDate)} · {s.dayOff ? 'Franco' : timeRange(s)}</span>
                    <span className="block text-xs text-slate-500">{s.branchName}</span>
                  </button>
                </li>
              ))}
            </ul>
          </>
        )}
      </div>
    </Modal>
  )
}
