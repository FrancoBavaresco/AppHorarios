import type { CalendarShift } from '../../types/calendar'
import type { ShiftType } from '../../types/schedule'
import { dayNum, isWeekend, todayIso, WEEKDAY_HEADERS, weeksOfMonth } from '../../utils/dates'
import ShiftChip from './ShiftChip'

interface Props {
  year: number
  month: number
  shifts: CalendarShift[]
  shiftTypes: ShiftType[]
  showBranch?: boolean
  onShiftClick?: (s: CalendarShift) => void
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
            return (
              <div key={d} className={`min-h-20 border-r border-slate-100 p-1 last:border-r-0 sm:min-h-24 ${!inMonth ? 'bg-slate-50/70' : isWeekend(d) ? 'bg-slate-50/40' : ''}`}>
                <div className={`mb-1 text-right text-xs ${!inMonth ? 'text-slate-300' : d === today ? 'font-bold text-indigo-600' : 'text-slate-500'}`}>
                  {d === today && inMonth ? <span className="rounded-full bg-indigo-600 px-1.5 text-white">{dayNum(d)}</span> : dayNum(d)}
                </div>
                <div className="space-y-0.5">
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
