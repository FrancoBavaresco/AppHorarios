import { useEffect, useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import ShortcutCards from '../../components/dashboard/ShortcutCards'
import ClockCard from '../../components/hours/ClockCard'
import { Card, InfoNote } from '../../components/ui'
import { calendarApi, swapsApi } from '../../services/calendar'
import { absencesApi } from '../../services/absences'
import type { Absence } from '../../types/absence'
import { absenceDays } from '../../components/absence/AbsenceItem'
import { vacationsApi } from '../../services/vacations'
import type { Vacation } from '../../types/vacation'
import { formatDate } from '../../utils/format'
import { useAuth } from '../../hooks/useAuth'
import type { CalendarShift, CalendarView, Swap } from '../../types/calendar'
import type { ShiftType } from '../../types/schedule'
import { addDays, dayPhrase, parseIso, shortDate, timeRange, todayIso } from '../../utils/dates'

/** Panel personal del empleado: saludo con el próximo turno, lo que espera su respuesta, los cuatro turnos que siguen y cards para ir a lo demás. El encargado y el dueño ven su propio inicio (ManagerPanel). */
export default function PersonalPanel() {
  const today = todayIso()
  const [next, setNext] = useState<CalendarView | null>(null)
  const [mine, setMine] = useState<Swap[]>([])
  // Próximo turno publicado sin límite de días (para cuando no hay nada en los próximos 30)
  const [later, setLater] = useState<{ next: string | null } | null>(null)
  const [failed, setFailed] = useState(false)
  const [attempt, setAttempt] = useState(0)
  const navigate = useNavigate()

  useEffect(() => {
    const fail = () => setFailed(true)
    calendarApi.view({ from: today, to: addDays(today, 30), mine: true }).then(setNext).catch(fail)
    swapsApi.mine().then(setMine).catch(() => {})
    calendarApi.around(addDays(today, 1)).then(setLater).catch(fail)
  }, [today, attempt])

  function retry() {
    setFailed(false)
    setAttempt((n) => n + 1)
  }

  const types = new Map((next?.shiftTypes ?? []).map((t) => [t.id, t]))
  const now = new Date()
  // Solo los turnos propios, en orden, sin los que ya terminaron hoy (los francos de hoy siguen)
  const upcoming = (next?.shifts ?? []).filter((s) => s.mine && s.workDate <= addDays(today, 13)
    && (s.dayOff || !s.startTime || !s.endTime || bounds(s).end > now))
    .sort((a, b) => a.workDate.localeCompare(b.workDate) || (a.startTime ?? '').localeCompare(b.startTime ?? '')).slice(0, 4)
  const toAnswer = mine.filter((w) => w.canAccept)

  return (
    <div className="grid gap-4 lg:grid-cols-3">
      <div className="lg:col-span-3"><NextShiftHero view={next} types={types} later={later} failed={failed} onRetry={retry} /></div>
      {toAnswer.length > 0 && (
        <Link to="/swaps" className="flex flex-wrap items-center gap-3 rounded-xl border border-amber-200 bg-amber-50 px-4 py-3 text-amber-800 lg:col-span-3">
          <p className="min-w-0 flex-1 font-semibold">{toAnswer.length === 1 ? 'Un compañero te propone cambiar un turno' : `Te proponen ${toAnswer.length} cambios de turno`}</p>
          <span className="text-sm font-semibold">Responder →</span>
        </Link>
      )}
      <CurrentAbsence />
      <UpcomingVacation />
      {/* Sin ningún turno publicado, o si no se pudo leer, la tarjeta de arriba ya lo dice */}
      {!(next && later && upcoming.length === 0 && !later.next) && !(failed && upcoming.length === 0) && <Card className="lg:col-span-3">
        <div className="mb-2 flex items-center justify-between">
          <h2 className="font-semibold">Tus próximos turnos</h2>
          <Link to="/my-schedule" className="text-sm font-medium link">Ver todo mi horario</Link>
        </div>
        {!next || (upcoming.length === 0 && !later) ? <p className="text-sm text-slate-500">Cargando…</p> : upcoming.length === 0 ? (
          later?.next ? (
            <InfoNote action="Ver en mi horario" onAction={() => navigate('/my-schedule')}>
              No tenés turnos en las próximas dos semanas. El próximo es <strong>{dayPhrase(later.next)}</strong>.
            </InfoNote>
          ) : (
            <InfoNote>No tenés más turnos publicados por ahora. Cuando tu encargado publique el horario te va a llegar un aviso.</InfoNote>
          )
        ) : (
          <ul className="divide-y divide-slate-200">
            {upcoming.map((s) => {
              const type = s.shiftTypeId != null ? types.get(s.shiftTypeId) : undefined
              return (
                <li key={s.id} className="flex items-stretch gap-3 py-2.5">
                  <span aria-hidden className="w-1 shrink-0 rounded-full" style={{ backgroundColor: type?.color ?? (s.dayOff ? '#94a3b8' : '#dc2626') }} />
                  <div className="grid flex-1 gap-x-4 sm:grid-cols-[11rem_12rem_1fr] sm:items-center">
                    <span className={`font-medium ${s.workDate === today ? 'text-indigo-600' : ''}`}>{longDay(s.workDate, today)}</span>
                    <span className={s.dayOff ? 'italic text-slate-600' : 'font-semibold tabular-nums'}>
                      {s.dayOff ? 'Franco' : timeRange(s)}
                    </span>
                    <span className="text-sm text-slate-600">
                      {s.branchName}{!s.dayOff && type ? ` · ${type.name}` : ''}
                    </span>
                  </div>
                </li>
              )
            })}
          </ul>
        )}
      </Card>}
      <ClockCard />
      <div className="lg:col-span-3">
        <ShortcutCards title="¿Qué querés hacer?" items={[
          { to: '/my-schedule', icon: 'calendarCheck', title: 'Mi horario', text: 'Tus turnos del mes o de la semana' },
          { to: '/team', icon: 'users', title: 'Compañeros', text: 'Con quién trabajás cada día' },
          { to: '/swaps', icon: 'swap', title: 'Cambiar un turno', text: 'Proponele un cambio a un compañero', badge: toAnswer.length },
          { to: '/vacations', icon: 'sun', title: 'Vacaciones', text: 'Pedí tus días y mirá la respuesta' },
          { to: '/absences', icon: 'alert', title: 'No puedo ir', text: 'Avisá una falta o una licencia' },
          { to: '/statistics', icon: 'clock', title: 'Mis horas', text: 'Programadas, registradas y extras' },
        ]} />
      </div>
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
function NextShiftHero({ view, types, later, failed, onRetry }: {
  view: CalendarView | null; types: Map<number, ShiftType>; later: { next: string | null } | null; failed: boolean; onRetry: () => void
}) {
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
        {!shift && failed ? (
          <div role="alert">
            <p className="text-white/90">No pudimos leer tus turnos. Revisá tu conexión.</p>
            <button type="button" onClick={onRetry} className="mt-3 min-h-11 rounded-lg bg-white px-4 text-sm font-semibold text-black hover:bg-white/90">Reintentar</button>
          </div>
        ) : !view || (!shift && !later) ? <p className="text-white/80">Buscando tu próximo turno…</p> : !shift ? (
          later?.next && later.next > addDays(today, 30) ? (
            <>
              <p className="text-xs font-semibold uppercase tracking-wide text-white/75">Tu próximo turno</p>
              <p className="mt-1 text-lg font-semibold">{dayPhrase(later.next).replace(/^el /, '').replace(/^./, (c) => c.toUpperCase())}</p>
              <p className="text-sm text-white/80">No tenés turnos en el próximo mes. <Link to="/my-schedule" className="font-semibold underline">Ver en mi horario</Link></p>
            </>
          ) : (
            <p className="text-white/90">No tenés más turnos publicados por ahora. Cuando tu encargado publique el horario te va a llegar un aviso.</p>
          )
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
            {!working && <p className="mt-1 text-sm"><Link to={`/absences?day=${shift.workDate}`} className="inline-flex min-h-11 items-center font-semibold underline underline-offset-2">¿No podés ir? Avisá</Link></p>}
          </>
        )}
      </div>
    </section>
  )
}

/** «Hoy · sábado 19/12», «Mañana · domingo 20/12» o «Lunes 21/12». */
function longDay(iso: string, today: string) {
  const weekday = parseIso(iso).toLocaleDateString('es-AR', { weekday: 'long' })
  const label = `${weekday} ${shortDate(iso)}`
  if (iso === today) return `Hoy · ${label}`
  if (iso === addDays(today, 1)) return `Mañana · ${label}`
  return label[0].toUpperCase() + label.slice(1)
}

/** Ausencia propia en curso o próxima: avisada (falta que la confirmen) o confirmada. */
function CurrentAbsence() {
  const today = todayIso()
  const [list, setList] = useState<Absence[]>([])
  useEffect(() => { absencesApi.mine().then(setList).catch(() => {}) }, [])
  const a = list.filter((x) => (x.status === 'CONFIRMED' || x.status === 'REPORTED') && x.endsOn >= today)
    .sort((x, y) => x.startsOn.localeCompare(y.startsOn))[0]
  if (!a) return null
  const confirmed = a.status === 'CONFIRMED'
  return (
    <Link to="/absences" className={`flex flex-wrap items-center gap-3 rounded-xl px-4 py-3 lg:col-span-3 ${confirmed ? 'border-l-4 border-absence-bar bg-absence text-absence-text' : 'border border-amber-200 bg-amber-50 text-amber-800'}`}>
      <div className="min-w-0 flex-1">
        <p className="font-semibold">{confirmed ? 'Ausencia confirmada' : 'Avisaste que no vas'}</p>
        <p className="text-sm">{absenceDays(a)}{confirmed ? '' : ' · esperando que tu encargado lo confirme'}</p>
      </div>
      <span className="text-sm font-semibold">Ver →</span>
    </Link>
  )
}

/** Próximas vacaciones propias (aprobadas o pendientes) o las que están en curso. */
function UpcomingVacation() {
  const today = todayIso()
  const [list, setList] = useState<Vacation[]>([])
  useEffect(() => { vacationsApi.mine().then(setList).catch(() => {}) }, [])
  const v = list.filter((x) => (x.status === 'APPROVED' || x.status === 'PENDING') && x.endsOn >= today)
    .sort((a, b) => a.startsOn.localeCompare(b.startsOn))[0]
  if (!v) return null
  const now = v.startsOn <= today
  const approved = v.status === 'APPROVED'
  return (
    <Link to="/vacations" className={`flex flex-wrap items-center gap-3 rounded-xl px-4 py-3 lg:col-span-3 ${approved ? 'border-l-4 border-vacation-bar bg-vacation text-vacation-text' : 'border border-amber-200 bg-amber-50 text-amber-800'}`}>
      <span aria-hidden className="text-2xl">{approved ? '🌴' : '⏳'}</span>
      <div className="min-w-0 flex-1">
        <p className="font-semibold">{now && approved ? 'Estás de vacaciones' : approved ? 'Tus próximas vacaciones' : 'Pediste vacaciones'}</p>
        <p className="text-sm">Del {formatDate(v.startsOn)} al {formatDate(v.endsOn)} · {v.days} días{approved ? '' : ' · esperando aprobación'}</p>
      </div>
      <span className="text-sm font-semibold">Ver →</span>
    </Link>
  )
}
