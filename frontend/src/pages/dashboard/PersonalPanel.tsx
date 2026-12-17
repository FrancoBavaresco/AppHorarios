import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import ShiftChip from '../../components/calendar/ShiftChip'
import ClockCard from '../../components/hours/ClockCard'
import { Card } from '../../components/ui'
import { calendarApi, swapsApi } from '../../services/calendar'
import type { CalendarView, Swap } from '../../types/calendar'
import { addDays, shortDate, todayIso, weekdayShort } from '../../utils/dates'

/** Panel personal: fichaje, próximos turnos y solicitudes de intercambio. El encargado no tiene horario: solo ve los intercambios a aprobar. */
export default function PersonalPanel({ isManager }: { isManager: boolean }) {
  const today = todayIso()
  const [next, setNext] = useState<CalendarView | null>(null)
  const [mine, setMine] = useState<Swap[]>([])
  const [toApprove, setToApprove] = useState<Swap[]>([])

  useEffect(() => {
    if (isManager) {
      swapsApi.all(true).then(setToApprove).catch(() => {})
      return
    }
    calendarApi.view({ from: today, to: addDays(today, 13), mine: true }).then(setNext).catch(() => {})
    swapsApi.mine().then(setMine).catch(() => {})
  }, [today, isManager])

  const types = new Map((next?.shiftTypes ?? []).map((t) => [t.id, t]))
  const upcoming = (next?.shifts ?? []).slice(0, 6)
  const toAnswer = mine.filter((w) => w.canAccept)
  const waiting = mine.filter((w) => w.canCancel)

  if (isManager) return (
    <Card>
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2 className="font-semibold">Intercambios esperando tu aprobación</h2>
          <p className="text-sm text-slate-500">Los empleados proponen intercambios de turnos y vos los aprobás o rechazás.</p>
        </div>
        <span className={`text-2xl font-bold tabular-nums ${toApprove.length ? 'text-indigo-600' : 'text-slate-400'}`}>{toApprove.length}</span>
        <Link to="/swaps" className="text-sm font-medium text-indigo-600 hover:underline">Ver intercambios</Link>
      </div>
    </Card>
  )

  return (
    <div className="grid gap-4 lg:grid-cols-3">
      <div className="lg:col-span-3"><ClockCard /></div>
      <Card className="lg:col-span-2">
        <div className="mb-3 flex items-center justify-between">
          <h2 className="font-semibold">Tus próximos turnos</h2>
          <Link to="/my-schedule" className="text-sm font-medium text-indigo-600 hover:underline">Ver mi horario</Link>
        </div>
        {!next ? <p className="text-sm text-slate-500">Cargando…</p> : upcoming.length === 0 ? (
          <p className="text-sm text-slate-500">No tenés turnos publicados en los próximos 14 días.</p>
        ) : (
          <ul className="space-y-2">
            {upcoming.map((s) => (
              <li key={s.id} className="flex items-center gap-3">
                <span className={`w-16 shrink-0 text-sm ${s.workDate === today ? 'font-bold text-indigo-600' : 'text-slate-500'}`}>
                  {s.workDate === today ? 'Hoy' : `${weekdayShort(s.workDate)} ${shortDate(s.workDate)}`}
                </span>
                <div className="flex-1"><ShiftChip shift={s} types={types} showBranch /></div>
              </li>
            ))}
          </ul>
        )}
      </Card>
      <Card>
        <div className="mb-3 flex items-center justify-between">
          <h2 className="font-semibold">Intercambios</h2>
          <Link to="/swaps" className="text-sm font-medium text-indigo-600 hover:underline">Ver todos</Link>
        </div>
        <ul className="space-y-2 text-sm">
          <li className="flex justify-between"><span>Te proponen</span>
            <span className={`font-semibold ${toAnswer.length ? 'text-amber-700' : 'text-slate-400'}`}>{toAnswer.length}</span></li>
          <li className="flex justify-between"><span>Enviadas pendientes</span>
            <span className="font-semibold text-slate-600">{waiting.length}</span></li>
        </ul>
        <p className="mt-3 text-xs text-slate-500">Para proponer uno, tocá un turno tuyo en «Mi horario» o uno de un compañero en «Compañeros».</p>
      </Card>
    </div>
  )
}
