import { useCallback, useEffect, useRef, useState } from 'react'
import { Link } from 'react-router-dom'
import MonthCalendar, { AbsenceTag, BranchTag, DayLegend, dayTone, HolidayTag, otherBranch, TONE_CELL, VacationTag } from '../../components/calendar/MonthCalendar'
import { absencesApi } from '../../services/absences'
import { vacationsApi } from '../../services/vacations'
import { useHolidays } from '../../hooks/useHolidays'
import { changeNote } from '../../components/calendar/ShiftChip'
import SwapRequestDialog from '../../components/calendar/SwapRequestDialog'
import WeekShiftCard from '../../components/calendar/WeekShiftCard'
import { Alert, Card, InfoNote, Modal } from '../../components/ui'
import { calendarApi } from '../../services/calendar'
import type { CalendarShift, CalendarView } from '../../types/calendar'
import { addDays, dayPhrase, lastDayOfMonth, mondayOf, monthLabel, monthName, shiftMonth, shortDate, timeRange, todayIso, weekdayShort, ymOf } from '../../utils/dates'

type View = 'month' | 'week'
/** Aviso cuando el período no tiene turnos (o ya no le quedan): adónde están los próximos. */
type Hint = { kind: 'empty' | 'noneLeft'; next: string | null; previous: string | null }

/** RF-05: calendario personal mensual y semanal. Desde un turno se propone un intercambio. */
export default function MySchedulePage() {
  const today = todayIso()
  const [view, setView] = useState<View>('month')
  const [ym, setYm] = useState({ year: Number(today.slice(0, 4)), month: Number(today.slice(5, 7)) })
  const [week, setWeek] = useState(mondayOf(today))
  const [data, setData] = useState<CalendarView | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [selected, setSelected] = useState<CalendarShift | null>(null)
  const [swapFrom, setSwapFrom] = useState<CalendarShift | null>(null)
  const [hint, setHint] = useState<Hint | null>(null)
  // Al abrir, si el mes actual no tiene turnos pendientes se salta al mes del próximo turno (una sola vez)
  const autoJump = useRef(true)
  const [jumpedFrom, setJumpedFrom] = useState<{ year: number; month: number; hadShifts: boolean } | null>(null)

  const from = view === 'month' ? `${ym.year}-${String(ym.month).padStart(2, '0')}-01` : week
  const to = view === 'month' ? lastDayOfMonth(ym.year, ym.month) : addDays(week, 6)
  const holidays = useHolidays(from, to)
  // Vista semanal: turnos publicados de compañeros (desde el día anterior, por los nocturnos) para «Con …»
  const [team, setTeam] = useState<CalendarShift[] | undefined>(undefined)
  useEffect(() => {
    if (view !== 'week') return
    let alive = true
    setTeam(undefined)
    calendarApi.view({ from: addDays(from, -1), to }).then((v) => { if (alive) setTeam(v.shifts) }).catch(() => { /* opcional */ })
    return () => { alive = false }
  }, [view, from, to])

  // Vacaciones aprobadas propias (se pintan en el mes y la semana)
  const [vacations, setVacations] = useState<{ startsOn: string; endsOn: string }[]>([])
  useEffect(() => {
    vacationsApi.mine().then((l) => setVacations(l.filter((v) => v.status === 'APPROVED'))).catch(() => { /* opcional */ })
  }, [])
  const [absences, setAbsences] = useState<{ startsOn: string; endsOn: string }[]>([])
  useEffect(() => {
    absencesApi.mine().then((l) => setAbsences(l.filter((a) => a.status === 'CONFIRMED'))).catch(() => { /* opcional */ })
  }, [])
  const onVacation = (d: string) => vacations.some((v) => d >= v.startsOn && d <= v.endsOn)

  const load = useCallback(() => {
    setError(null)
    setHint(null)
    calendarApi.view({ from, to, mine: true }).then(setData).catch(() => setError('No se pudo cargar tu horario.'))
  }, [from, to])
  useEffect(() => { load() }, [load])

  useEffect(() => {
    if (!data || data.from !== from) return
    const own = data.shifts.filter((s) => !s.dayOff)
    const hasToday = from <= today && today <= to
    const empty = own.length === 0
    const noneLeft = !empty && hasToday && !own.some((s) => s.workDate >= today)
    const first = autoJump.current
    if (!empty && !noneLeft) { autoJump.current = false; return }
    let stale = false
    calendarApi.around(noneLeft ? today : from).then((r) => {
      if (stale) return
      autoJump.current = false
      if (first && view === 'month' && hasToday && r.next && r.next > to) {
        setJumpedFrom({ ...ym, hadShifts: !empty })
        setYm(ymOf(r.next))
        return
      }
      setHint({ kind: noneLeft ? 'noneLeft' : 'empty', ...r })
    }).catch(() => { /* el aviso es opcional */ })
    return () => { stale = true }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [data])

  /** Lleva el calendario al período de esa fecha (mes o semana, según la vista). */
  function goTo(iso: string) {
    setJumpedFrom(null)
    if (view === 'month') setYm(ymOf(iso))
    else setWeek(mondayOf(iso))
  }
  const periodName = view === 'month' ? `En ${monthName(ym.month)}` : from <= today && today <= to ? 'Esta semana' : `Del ${shortDate(from)} al ${shortDate(to)}`
  const periodOf = (iso: string) => view === 'month' ? `Ver ${monthLabel(ymOf(iso).year, ymOf(iso).month).toLowerCase()}` : 'Ver esa semana'

  const shifts = data?.shifts ?? []
  const types = new Map((data?.shiftTypes ?? []).map((t) => [t.id, t]))
  const work = shifts.filter((s) => !s.dayOff)
  const hours = work.reduce((a, s) => a + s.hours, 0)
  const branches = new Set(shifts.map((s) => s.branchName))
  const homeBranchId = data?.people.find((p) => p.me)?.branchId ?? null
  const anyElsewhere = shifts.some((s) => otherBranch([s], homeBranchId))

  function move(delta: number) {
    setJumpedFrom(null)
    if (view === 'month') setYm(shiftMonth(ym.year, ym.month, delta))
    else setWeek(addDays(week, 7 * delta))
  }

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h1 className="text-2xl font-bold">Mi horario</h1>
        <Link to="/swaps" className="text-sm font-medium link">Mis intercambios</Link>
      </div>

      <div className="flex flex-wrap items-center gap-2">
        <div className="flex rounded-lg border border-slate-300 bg-surface p-0.5 text-sm" role="tablist" aria-label="Vista">
          {(['month', 'week'] as const).map((v) => (
            <button key={v} role="tab" aria-selected={view === v} onClick={() => setView(v)}
                    className={`rounded-md px-3 py-1 max-sm:min-h-11 ${view === v ? 'bg-indigo-600 text-white' : 'text-slate-600'}`}>
              {v === 'month' ? 'Mes' : 'Semana'}
            </button>
          ))}
        </div>
        <div className="flex items-center gap-1 text-sm">
          <button className="rounded-md border border-slate-300 bg-surface px-2 py-1 max-sm:min-h-11 max-sm:min-w-11" aria-label="Anterior" onClick={() => move(-1)}>‹</button>
          <span className="min-w-36 px-1 text-center font-medium">
            {view === 'month' ? monthLabel(ym.year, ym.month) : `${shortDate(week)} – ${shortDate(addDays(week, 6))}`}
          </span>
          <button className="rounded-md border border-slate-300 bg-surface px-2 py-1 max-sm:min-h-11 max-sm:min-w-11" aria-label="Siguiente" onClick={() => move(1)}>›</button>
          <button className="ml-1 text-xs link"
                  onClick={() => { setJumpedFrom(null); setYm({ year: Number(today.slice(0, 4)), month: Number(today.slice(5, 7)) }); setWeek(mondayOf(today)) }}>
            Hoy
          </button>
        </div>
        {data && (
          <p className="ml-auto text-sm text-slate-600">
            <span className="font-semibold">{work.length}</span> turnos · <span className="font-semibold">{Math.round(hours * 10) / 10}</span> h ·{' '}
            <span className="font-semibold">{shifts.length - work.length}</span> francos
          </p>
        )}
      </div>

      {error && <Alert>{error}</Alert>}
      {jumpedFrom && (
        <InfoNote action={`Volver a ${monthName(jumpedFrom.month)}`}
                  onAction={() => { setYm({ year: jumpedFrom.year, month: jumpedFrom.month }); setJumpedFrom(null) }}>
          {jumpedFrom.hadShifts ? `Ya no te quedan turnos en ${monthName(jumpedFrom.month)}.` : `En ${monthName(jumpedFrom.month)} no tenés turnos publicados.`}{' '}
          Te mostramos <strong>{monthLabel(ym.year, ym.month).toLowerCase()}</strong>, donde está tu próximo turno.
        </InfoNote>
      )}
      {!jumpedFrom && hint && (
        hint.next ? (
          <InfoNote action={periodOf(hint.next)} onAction={() => goTo(hint.next!)}>
            {hint.kind === 'noneLeft' ? `Ya no te quedan turnos ${view === 'month' ? 'este mes' : 'esta semana'}.` : `${periodName} no tenés turnos publicados.`}{' '}
            Tu próximo turno es <strong>{dayPhrase(hint.next)}</strong>.
          </InfoNote>
        ) : hint.previous ? (
          <InfoNote action={hint.kind === 'empty' ? periodOf(hint.previous) : undefined} onAction={() => goTo(hint.previous!)}>
            {hint.kind === 'noneLeft' ? `Ya no te quedan turnos ${view === 'month' ? 'este mes' : 'esta semana'}` : `${periodName} no tenés turnos publicados`}
            {' '}y todavía no se publicaron turnos tuyos más adelante. {hint.kind === 'empty' && <>Tu último turno fue <strong>{dayPhrase(hint.previous)}</strong>.</>}
          </InfoNote>
        ) : (
          <InfoNote>Todavía no tenés turnos publicados. Cuando tu encargado publique el horario te va a llegar un aviso.</InfoNote>
        )
      )}
      {!data ? <p className="text-slate-500">Cargando…</p> : view === 'month' ? (
        <MonthCalendar year={ym.year} month={ym.month} shifts={shifts} shiftTypes={data.shiftTypes}
                       showBranch={branches.size > 1} onShiftClick={setSelected} homeBranchId={homeBranchId} vacations={vacations} absences={absences} />
      ) : (
        <Card className="p-0">
          <ul className="divide-y divide-slate-100">
            {Array.from({ length: 7 }, (_, i) => addDays(week, i)).map((d) => {
              const list = shifts.filter((s) => s.workDate === d)
              const tone = dayTone(d, today, list)
              const elsewhere = otherBranch(list, homeBranchId)
              const holiday = holidays.get(d)
              const vacation = onVacation(d)
              const absent = absences.some((a) => d >= a.startsOn && d <= a.endsOn)
              return (
                <li key={d} aria-current={tone === 'today' ? 'date' : undefined} className={`flex gap-4 px-4 py-3 ${absent && tone !== 'today' ? 'bg-absence' : vacation && tone !== 'today' ? 'bg-vacation' : TONE_CELL[tone]} ${elsewhere && tone !== 'today' ? 'ring-2 ring-inset ring-amber-500' : ''} ${holiday ? 'border-l-4 border-l-emerald-500' : ''}`}>
                  <div className="w-14 shrink-0 text-center">
                    <div className={`text-xs uppercase ${tone === 'today' ? 'font-bold text-indigo-600' : 'text-slate-400'}`}>{tone === 'today' ? 'Hoy' : weekdayShort(d)}</div>
                    <div className={`text-lg font-semibold ${tone === 'today' ? 'text-indigo-600' : tone === 'past' ? 'text-slate-400' : ''}`}>{shortDate(d)}</div>
                  </div>
                  <div className={`min-w-0 flex-1 space-y-1.5 ${tone === 'past' ? 'opacity-60' : ''}`}>
                    {holiday && <div><HolidayTag name={holiday} full /></div>}
                    {elsewhere && <BranchTag name={elsewhere} />}
                    {absent && <div><AbsenceTag /></div>}
                    {vacation && <div><VacationTag full /></div>}
                    {list.length === 0 ? vacation || absent ? null : <p className="py-2 text-sm text-slate-400">Sin turno asignado</p> : list.map((s) => (
                      <WeekShiftCard key={s.id} shift={s} types={types} team={team} onClick={() => setSelected(s)} />
                    ))}
                  </div>
                </li>
              )
            })}
          </ul>
        </Card>
      )}
      {data && <DayLegend otherBranches={anyElsewhere} holidays={holidays.size > 0} vacations={vacations.some((v) => v.endsOn >= from && v.startsOn <= to)} absences={absences.some((a) => a.endsOn >= from && a.startsOn <= to)} />}

      {selected && (
        <Modal title="Turno" onClose={() => setSelected(null)}>
          <div className="space-y-3 text-sm">
            <p className="text-lg font-semibold">
              {weekdayShort(selected.workDate)} {shortDate(selected.workDate)} · {selected.dayOff ? 'Franco' : timeRange(selected)}
              {selected.overnight && <span className="text-sm font-normal text-indigo-700"> (termina al día siguiente)</span>}
            </p>
            <dl className="grid grid-cols-2 gap-2">
              <div><dt className="text-slate-500">Sucursal</dt><dd>{selected.branchName}</dd></div>
              <div><dt className="text-slate-500">Tipo</dt><dd>{selected.shiftTypeId ? types.get(selected.shiftTypeId)?.name : selected.dayOff ? 'Franco' : 'Personalizado'}</dd></div>
              {!selected.dayOff && <div><dt className="text-slate-500">Horas</dt><dd>{selected.hours}</dd></div>}
              {changeNote(selected) && <div className="col-span-2"><dt className="text-slate-500">Cambios</dt><dd>{changeNote(selected)}</dd></div>}
            </dl>
            {selected.notes && <p className="rounded-lg bg-slate-50 px-3 py-2">{selected.notes}</p>}
            {selected.swappable ? (
              <button onClick={() => { setSwapFrom(selected); setSelected(null) }}
                      className="rounded-lg bg-indigo-600 px-4 py-2 font-semibold text-white hover:bg-indigo-500">
                Proponer intercambio
              </button>
            ) : (
              <p className="text-sm text-slate-600">Este turno no se puede intercambiar (ya pasó o tuvo cambios).</p>
            )}
            {!selected.dayOff && selected.workDate >= today && <p><Link to={`/absences?day=${selected.workDate}`} className="font-medium link">Avisar que no puedo ir</Link></p>}
          </div>
        </Modal>
      )}
      {swapFrom && <SwapRequestDialog fixed={swapFrom} onDone={load} onClose={() => setSwapFrom(null)} />}
    </div>
  )
}
