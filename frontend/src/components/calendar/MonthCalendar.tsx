import type { CalendarShift } from '../../types/calendar'
import type { ShiftType } from '../../types/schedule'
import { dayNum, todayIso, WEEKDAY_HEADERS, weeksOfMonth } from '../../utils/dates'
import ShiftChip from './ShiftChip'

interface Props {
  year: number
  month: number
  shifts: CalendarShift[]
  shiftTypes: ShiftType[]
  showBranch?: boolean
  onShiftClick?: (s: CalendarShift) => void
}

export type DayTone = 'today' | 'past' | 'work' | 'free'

/** Estado de un día para pintarlo: hoy resalta sobre todo; lo pasado se apaga; con turno de trabajo o libre (sin turno o franco). */
export function dayTone(day: string, today: string, list: CalendarShift[]): DayTone {
  if (day === today) return 'today'
  if (day < today) return 'past'
  return list.some((s) => !s.dayOff) ? 'work' : 'free'
}

export const TONE_CELL: Record<DayTone, string> = {
  today: 'bg-indigo-100 ring-2 ring-inset ring-indigo-600',
  past: 'bg-slate-100',
  work: 'bg-indigo-50',
  free: 'bg-surface',
}

/** Referencia de colores debajo del calendario. */
export function DayLegend() {
  const items: [DayTone, string][] = [['today', 'Hoy'], ['work', 'Con turno'], ['free', 'Libre o franco'], ['past', 'Ya pasó']]
  return (
    <ul className="flex flex-wrap gap-x-4 gap-y-1 text-xs text-slate-600" aria-label="Referencia de colores">
      {items.map(([tone, label]) => (
        <li key={tone} className="inline-flex items-center gap-1.5">
          <span aria-hidden className={`h-3.5 w-3.5 rounded border border-slate-300 ${TONE_CELL[tone]}`} />{label}
        </li>
      ))}
    </ul>
  )
}

/** Calendario mensual clásico (lunes a domingo) con los turnos de cada día. */
export default function MonthCalendar({ year, month, shifts, shiftTypes, showBranch, onShiftClick }: Props) {
  const types = new Map(shiftTypes.map((t) => [t.id, t]))
  const byDay = new Map<string, CalendarShift[]>()
  shifts.forEach((s) => byDay.set(s.workDate, [...(byDay.get(s.workDate) ?? []), s]))
  const today = todayIso()
  const prefix = `${year}-${String(month).padStart(2, '0')}`

  return (
    <div className="overflow-hidden rounded-xl border border-slate-200 bg-surface">
      <div className="grid grid-cols-7 border-b border-slate-200 bg-slate-50 text-center text-xs font-medium uppercase text-slate-500">
        {WEEKDAY_HEADERS.map((d) => <div key={d} className="py-2">{d}</div>)}
      </div>
      {weeksOfMonth(year, month).map((week) => (
        <div key={week[0]} className="grid grid-cols-7 border-b border-slate-100 last:border-b-0">
          {week.map((d) => {
            const inMonth = d.startsWith(prefix)
            const list = inMonth ? byDay.get(d) ?? [] : []
            const tone = dayTone(d, today, list)
            return (
              <div key={d} aria-current={tone === 'today' ? 'date' : undefined}
                   className={`min-h-20 border-r border-slate-200 p-1 last:border-r-0 sm:min-h-24 ${!inMonth ? 'bg-slate-50 opacity-60' : TONE_CELL[tone]}`}>
                <div className={`mb-1 flex items-center justify-end gap-1 text-xs ${!inMonth ? 'text-slate-300' : tone === 'past' ? 'text-slate-400' : 'text-slate-600'}`}>
                  {tone === 'today' && inMonth ? (
                    <><span className="hidden font-semibold uppercase text-indigo-600 sm:inline">Hoy</span>
                      <span className="rounded-full bg-indigo-600 px-1.5 font-bold text-white">{dayNum(d)}</span></>
                  ) : dayNum(d)}
                </div>
                <div className={`space-y-0.5 ${tone === 'past' ? 'opacity-60' : ''}`}>
                  {list.map((s) => (
                    <ShiftChip key={s.id} shift={s} types={types} showBranch={showBranch}
                               onClick={onShiftClick ? () => onShiftClick(s) : undefined} />
                  ))}
                </div>
              </div>
            )
          })}
        </div>
      ))}
    </div>
  )
}
