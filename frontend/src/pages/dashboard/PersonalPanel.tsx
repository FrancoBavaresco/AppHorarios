import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import ShiftChip from '../../components/calendar/ShiftChip'
import ClockCard from '../../components/hours/ClockCard'
import { Card } from '../../components/ui'
import { calendarApi, swapsApi } from '../../services/calendar'
import { useAuth } from '../../hooks/useAuth'
import type { CalendarShift, CalendarView, Swap } from '../../types/calendar'
import type { ShiftType } from '../../types/schedule'
import { addDays, parseIso, shortDate, timeRange, todayIso, weekdayShort } from '../../utils/dates'

/** Panel personal: saludo con el próximo turno, fichaje, próximos turnos y solicitudes de intercambio. El encargado no tiene horario: solo ve los intercambios a aprobar. */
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
    calendarApi.view({ from: today, to: addDays(today, 30), mine: true }).then(setNext).catch(() => {})
    swapsApi.mine().then(setMine).catch(() => {})
  }, [today, isManager])

  const types = new Map((next?.shiftTypes ?? []).map((t) => [t.id, t]))
  const now = new Date()
  // Sin los turnos que ya terminaron hoy (los francos de hoy siguen)
  const upcoming = (next?.shifts ?? []).filter((s) => s.workDate <= addDays(today, 13)
    && (s.dayOff || !s.startTime || !s.endTime || bounds(s).end > now)).slice(0, 6)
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
      <div className="lg:col-span-3"><NextShiftHero view={next} types={types} /></div>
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

/** Inicio y fin del turno en hora local (fin al día siguiente si es nocturno). */
function bounds(s: CalendarShift) {
  const at = (iso: string, t: string) => { const d = parseIso(iso); const [h, m] = t.split(':').map(Number); d.setHours(h, m); return d }
  return { start: at(s.workDate, s.startTime!), end: at(s.overnight ? addDays(s.workDate, 1) : s.workDate, s.endTime!) }
}

function dayLabel(iso: string, today: string) {
  if (iso === today) return 'Hoy'
  if (iso === addDays(today, 1)) return 'Mañana'
  const text = parseIso(iso).toLocaleDateString('es-AR', { weekday: 'long', day: 'numeric', month: 'long' })
  return text[0].toUpperCase() + text.slice(1)
}

/** Lo primero que ve el empleado: «Hola, nombre» y su próximo turno publicado (o el que está en curso), con la sucursal. */
function NextShiftHero({ view, types }: { view: CalendarView | null; types: Map<number, ShiftType> }) {
  const { me } = useAuth()
  const now = new Date()
  const today = todayIso()
  const shift = (view?.shifts ?? []).find((s) => !s.dayOff && s.startTime && s.endTime && bounds(s).end > now)
  const working = shift ? bounds(shift).start <= now : false
  const type = shift?.shiftTypeId != null ? types.get(shift.shiftTypeId) : undefined

  return (
    <section aria-labelledby="hello" className="rounded-2xl bg-indigo-600 p-5 text-white shadow-sm sm:p-6">
      <h1 id="hello" className="text-3xl font-bold sm:text-4xl">Hola, {me?.firstName}</h1>
      <p className="mt-1 text-sm text-white/80">{me?.companyName}</p>
      <div className="mt-5 rounded-xl bg-white/10 p-4">
        {!view ? <p className="text-white/80">Buscando tu próximo turno…</p> : !shift ? (
          <p className="text-white/90">No tenés turnos publicados en los próximos 30 días.</p>
        ) : (
          <>
            <p className="text-xs font-semibold uppercase tracking-wide text-white/75">{working ? 'Tu turno de hoy · en curso' : 'Tu próximo turno'}</p>
            <p className="mt-1 text-lg font-semibold">{dayLabel(shift.workDate, today)}</p>
            <p className="text-3xl font-bold tabular-nums sm:text-4xl">{timeRange(shift, '')}</p>
            {shift.overnight && <p className="text-sm text-white/80">Termina al día siguiente</p>}
            <p className="mt-2 flex flex-wrap items-center gap-x-3 gap-y-1 text-white/90">
              <span className="inline-flex items-center gap-1.5">
                <svg aria-hidden viewBox="0 0 24 24" className="h-4 w-4 fill-current"><path d="M12 2a7 7 0 0 0-7 7c0 5.25 7 13 7 13s7-7.75 7-13a7 7 0 0 0-7-7Zm0 9.5A2.5 2.5 0 1 1 12 6.5a2.5 2.5 0 0 1 0 5Z" /></svg>
                <span className="font-medium">{shift.branchName}</span>
              </span>
              {type && <span className="text-white/75">· {type.name}</span>}
            </p>
          </>
        )}
      </div>
    </section>
  )
}
