import { useCallback, useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import MonthCalendar, { BranchTag, DayLegend, dayTone, otherBranch, TONE_CELL } from '../../components/calendar/MonthCalendar'
import ShiftChip from '../../components/calendar/ShiftChip'
import SwapRequestDialog from '../../components/calendar/SwapRequestDialog'
import { Alert, Card, Modal } from '../../components/ui'
import { calendarApi } from '../../services/calendar'
import type { CalendarShift, CalendarView } from '../../types/calendar'
import { addDays, lastDayOfMonth, mondayOf, monthLabel, shiftMonth, shortDate, timeRange, todayIso, weekdayShort } from '../../utils/dates'

type View = 'month' | 'week'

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

  const from = view === 'month' ? `${ym.year}-${String(ym.month).padStart(2, '0')}-01` : week
  const to = view === 'month' ? lastDayOfMonth(ym.year, ym.month) : addDays(week, 6)

  const load = useCallback(() => {
    setError(null)
    calendarApi.view({ from, to, mine: true }).then(setData).catch(() => setError('No se pudo cargar tu horario.'))
  }, [from, to])
  useEffect(() => { load() }, [load])

  const shifts = data?.shifts ?? []
  const types = new Map((data?.shiftTypes ?? []).map((t) => [t.id, t]))
  const work = shifts.filter((s) => !s.dayOff)
  const hours = work.reduce((a, s) => a + s.hours, 0)
  const branches = new Set(shifts.map((s) => s.branchName))
  const homeBranchId = data?.people.find((p) => p.me)?.branchId ?? null
  const anyElsewhere = shifts.some((s) => otherBranch([s], homeBranchId))

  function move(delta: number) {
    if (view === 'month') setYm(shiftMonth(ym.year, ym.month, delta))
    else setWeek(addDays(week, 7 * delta))
  }

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h1 className="text-2xl font-bold">Mi horario</h1>
        <Link to="/swaps" className="text-sm font-medium text-indigo-600 hover:underline">Mis intercambios</Link>
      </div>

      <div className="flex flex-wrap items-center gap-2">
        <div className="flex rounded-lg border border-slate-300 bg-surface p-0.5 text-sm" role="tablist" aria-label="Vista">
          {(['month', 'week'] as const).map((v) => (
            <button key={v} role="tab" aria-selected={view === v} onClick={() => setView(v)}
                    className={`rounded-md px-3 py-1 ${view === v ? 'bg-indigo-600 text-white' : 'text-slate-600'}`}>
              {v === 'month' ? 'Mes' : 'Semana'}
            </button>
          ))}
        </div>
        <div className="flex items-center gap-1 text-sm">
          <button className="rounded-md border border-slate-300 bg-surface px-2 py-1" aria-label="Anterior" onClick={() => move(-1)}>‹</button>
          <span className="min-w-36 px-1 text-center font-medium">
            {view === 'month' ? monthLabel(ym.year, ym.month) : `${shortDate(week)} – ${shortDate(addDays(week, 6))}`}
          </span>
          <button className="rounded-md border border-slate-300 bg-surface px-2 py-1" aria-label="Siguiente" onClick={() => move(1)}>›</button>
          <button className="ml-1 text-xs text-indigo-600 hover:underline"
                  onClick={() => { setYm({ year: Number(today.slice(0, 4)), month: Number(today.slice(5, 7)) }); setWeek(mondayOf(today)) }}>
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
      {!data ? <p className="text-slate-500">Cargando…</p> : view === 'month' ? (
        <MonthCalendar year={ym.year} month={ym.month} shifts={shifts} shiftTypes={data.shiftTypes}
                       showBranch={branches.size > 1} onShiftClick={setSelected} homeBranchId={homeBranchId} />
      ) : (
        <Card className="p-0">
          <ul className="divide-y divide-slate-100">
            {Array.from({ length: 7 }, (_, i) => addDays(week, i)).map((d) => {
              const list = shifts.filter((s) => s.workDate === d)
              const tone = dayTone(d, today, list)
              const elsewhere = otherBranch(list, homeBranchId)
              return (
                <li key={d} aria-current={tone === 'today' ? 'date' : undefined} className={`flex gap-4 px-4 py-3 ${TONE_CELL[tone]} ${elsewhere && tone !== 'today' ? 'ring-2 ring-inset ring-amber-500' : ''}`}>
                  <div className="w-14 shrink-0 text-center">
                    <div className={`text-xs uppercase ${tone === 'today' ? 'font-bold text-indigo-600' : 'text-slate-400'}`}>{tone === 'today' ? 'Hoy' : weekdayShort(d)}</div>
                    <div className={`text-lg font-semibold ${tone === 'today' ? 'text-indigo-600' : tone === 'past' ? 'text-slate-400' : ''}`}>{shortDate(d)}</div>
                  </div>
                  <div className={`flex-1 space-y-1 ${tone === 'past' ? 'opacity-60' : ''}`}>
                    {elsewhere && <BranchTag name={elsewhere} />}
                    {list.length === 0 ? <p className="py-2 text-sm text-slate-400">Sin turno asignado</p> : list.map((s) => (
                      <ShiftChip key={s.id} shift={s} types={types} showBranch onClick={() => setSelected(s)} />
                    ))}
                  </div>
                </li>
              )
            })}
          </ul>
        </Card>
      )}
      {data && <DayLegend otherBranches={anyElsewhere} />}
      {data && shifts.length === 0 && (
        <p className="text-sm text-slate-500">No tenés turnos publicados en este período.</p>
      )}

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
              {selected.status !== 'ACTIVE' && <div><dt className="text-slate-500">Estado</dt><dd>{selected.status === 'SWAPPED' ? 'Intercambiado' : 'Modificado'}</dd></div>}
            </dl>
            {selected.notes && <p className="rounded-lg bg-slate-50 px-3 py-2">{selected.notes}</p>}
            {selected.swappable ? (
              <button onClick={() => { setSwapFrom(selected); setSelected(null) }}
                      className="rounded-lg bg-indigo-600 px-4 py-2 font-semibold text-white hover:bg-indigo-500">
                Proponer intercambio
              </button>
            ) : (
              <p className="text-xs text-slate-500">Este turno no se puede intercambiar (ya pasó o tuvo cambios).</p>
            )}
          </div>
        </Modal>
      )}
      {swapFrom && <SwapRequestDialog fixed={swapFrom} onDone={load} onClose={() => setSwapFrom(null)} />}
    </div>
  )
}
