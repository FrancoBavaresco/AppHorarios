import type { CalendarShift } from '../../types/calendar'
import type { ShiftType } from '../../types/schedule'
import { dayNum, todayIso, WEEKDAY_HEADERS, weeksOfMonth } from '../../utils/dates'
import ShiftChip from './ShiftChip'
import { useHolidays } from '../../hooks/useHolidays'

interface Props {
  year: number
  month: number
  shifts: CalendarShift[]
  shiftTypes: ShiftType[]
  showBranch?: boolean
  onShiftClick?: (s: CalendarShift) => void
  /** Sucursal propia: los turnos en otra se marcan con un cartelito. */
  homeBranchId?: number | null
  /** Vacaciones aprobadas propias: el día se pinta y dice «Vacaciones». */
  vacations?: { startsOn: string; endsOn: string }[]
  /** Faltas y licencias propias confirmadas. */
  absences?: { startsOn: string; endsOn: string }[]
}

export type DayTone = 'today' | 'past' | 'work' | 'free'

/** Estado de un día para pintarlo: hoy resalta sobre todo; lo pasado se apaga; con turno de trabajo o libre (sin turno o franco). */
export function dayTone(day: string, today: string, list: CalendarShift[]): DayTone {
  if (day === today) return 'today'
  if (day < today) return 'past'
  return list.some((s) => !s.dayOff) ? 'work' : 'free'
}

export const TONE_CELL: Record<DayTone, string> = {
  today: 'bg-day-today ring-2 ring-inset ring-indigo-600',
  past: 'bg-past',
  work: 'bg-day-work',
  free: 'bg-surface',
}

/** Sucursal distinta de la propia en la que hay turno de trabajo ese día (para marcar la celda). */
export function otherBranch(list: CalendarShift[], homeBranchId?: number | null): string | null {
  if (homeBranchId == null) return null
  return list.find((s) => !s.dayOff && s.branchId !== homeBranchId)?.branchName ?? null
}

/** Cartelito con el nombre de la otra sucursal. */
export function BranchTag({ name, compact = false }: { name: string; compact?: boolean }) {
  return (
    <span title={`Turno en ${name}`}
          className={`inline-flex max-w-full items-center gap-1 truncate rounded bg-amber-500 py-0.5 text-[10px] font-semibold leading-none text-white ${compact ? 'px-1' : 'px-1.5'}`}>
      {!compact && <svg aria-hidden viewBox="0 0 24 24" className="h-2.5 w-2.5 shrink-0 fill-current"><path d="M12 2a7 7 0 0 0-7 7c0 5.25 7 13 7 13s7-7.75 7-13a7 7 0 0 0-7-7Zm0 9.5A2.5 2.5 0 1 1 12 6.5a2.5 2.5 0 0 1 0 5Z" /></svg>}
      <span className="truncate">{name}</span>
    </span>
  )
}

/** Cartelito de feriado (en pantallas angostas dice solo «Feriado»; el nombre completo, al pasar el mouse). */
export function HolidayTag({ name, full = false }: { name: string; full?: boolean }) {
  return (
    <span title={`Feriado: ${name}`}
          className={`inline-flex max-w-full items-center truncate rounded bg-emerald-100 py-0.5 font-semibold leading-none text-emerald-800 ring-1 ring-emerald-200 ${full ? 'px-1.5 text-[10px]' : 'px-0.5 text-[9px] sm:px-1.5 sm:text-[10px]'}`}>
      {full ? <span className="truncate">Feriado · {name}</span> : (
        <><span className="truncate sm:hidden">Feriado</span><span className="hidden truncate sm:inline">{name}</span></>
      )}
    </span>
  )
}

/** Referencia de colores debajo del calendario. */
export function DayLegend({ otherBranches = false, holidays = false, vacations = false, absences = false }: { otherBranches?: boolean; holidays?: boolean; vacations?: boolean; absences?: boolean }) {
  const items: [DayTone, string][] = [['today', 'Hoy'], ['work', 'Con turno'], ['free', 'Libre o franco'], ['past', 'Ya pasó']]
  return (
    <ul className="flex flex-wrap gap-x-4 gap-y-1 text-xs text-slate-600" aria-label="Referencia de colores">
      {items.map(([tone, label]) => (
        <li key={tone} className="inline-flex items-center gap-1.5">
          <span aria-hidden className={`h-3.5 w-3.5 rounded border border-slate-300 ${TONE_CELL[tone]}`} />{label}
        </li>
      ))}
      {holidays && (
        <li className="inline-flex items-center gap-1.5">
          <span aria-hidden className="h-3.5 w-3.5 rounded border-2 border-emerald-500 bg-emerald-100" />Feriado
        </li>
      )}
      {vacations && (
        <li className="inline-flex items-center gap-1.5">
          <span aria-hidden className="h-3.5 w-3.5 rounded border-l-4 border-vacation-bar bg-vacation" />Vacaciones
        </li>
      )}
      {absences && (
        <li className="inline-flex items-center gap-1.5">
          <span aria-hidden className="h-3.5 w-3.5 rounded border-l-4 border-absence-bar bg-absence" />Ausente
        </li>
      )}
      {otherBranches && (
        <li className="inline-flex items-center gap-1.5">
          <span aria-hidden className="h-3.5 w-3.5 rounded border-2 border-amber-500" />En otra sucursal
        </li>
      )}
    </ul>
  )
}

/** Cartelito de vacaciones aprobadas. */
export function VacationTag({ full = false }: { full?: boolean }) {
  return (
    <span className={`inline-flex items-center rounded border-l-4 border-vacation-bar bg-vacation py-0.5 font-semibold leading-none text-vacation-text ${full ? 'px-2 text-xs' : 'px-1 text-[9px] sm:text-[11px]'}`}>
      {full ? 'Vacaciones' : <><span className="sm:hidden" title="Vacaciones" aria-label="Vacaciones">Vacac.</span><span className="hidden sm:inline">Vacaciones</span></>}
    </span>
  )
}

/** Cartelito de falta o licencia confirmada (sin el motivo). */
export function AbsenceTag() {
  return <span className="inline-flex items-center rounded border-l-4 border-absence-bar bg-absence px-1 py-0.5 text-[10px] font-semibold leading-none text-absence-text sm:px-2 sm:text-xs">Ausente</span>
}

/** Calendario mensual clásico (lunes a domingo) con los turnos de cada día. */
export default function MonthCalendar({ year, month, shifts, shiftTypes, showBranch, onShiftClick, homeBranchId, vacations = [], absences = [] }: Props) {
  const types = new Map(shiftTypes.map((t) => [t.id, t]))
  const byDay = new Map<string, CalendarShift[]>()
  shifts.forEach((s) => byDay.set(s.workDate, [...(byDay.get(s.workDate) ?? []), s]))
  const today = todayIso()
  const prefix = `${year}-${String(month).padStart(2, '0')}`
  const weeks = weeksOfMonth(year, month)
  const holidays = useHolidays(weeks[0][0], weeks[weeks.length - 1][6])

  return (
    <div className="overflow-hidden rounded-xl border border-slate-200 bg-surface">
      <div className="grid grid-cols-7 bg-weekhead text-center text-xs font-semibold uppercase tracking-wide text-weekhead-text">
        {WEEKDAY_HEADERS.map((d, i) => <div key={d} className={`py-2 ${i >= 5 ? 'bg-weekhead-weekend' : ''}`}>{d}</div>)}
      </div>
      {weeks.map((week) => (
        <div key={week[0]} className="grid grid-cols-7 border-b border-slate-200 last:border-b-0">
          {week.map((d) => {
            const inMonth = d.startsWith(prefix)
            const list = inMonth ? byDay.get(d) ?? [] : []
            const tone = dayTone(d, today, list)
            const elsewhere = otherBranch(list, homeBranchId)
            const holiday = inMonth ? holidays.get(d) : undefined
            const vacation = inMonth && vacations.some((v) => d >= v.startsOn && d <= v.endsOn)
            const absent = inMonth && absences.some((a) => d >= a.startsOn && d <= a.endsOn)
            return (
              <div key={d} aria-current={tone === 'today' ? 'date' : undefined}
                   className={`@container flex min-h-20 flex-col border-r border-slate-200 p-1 last:border-r-0 sm:min-h-24 ${!inMonth ? 'bg-day-outside' : absent && tone !== 'today' ? 'bg-absence' : vacation && tone !== 'today' ? 'bg-vacation' : holiday && tone === 'free' ? 'bg-emerald-50' : TONE_CELL[tone]} ${elsewhere && tone !== 'today' ? 'ring-2 ring-inset ring-amber-500' : ''} ${holiday ? 'border-t-4 border-t-emerald-500' : ''}`}>
                {elsewhere && <div className="mb-0.5 flex sm:hidden"><BranchTag name={elsewhere} compact /></div>}
                <div className={`mb-1 flex items-center justify-end gap-1 text-xs ${!inMonth ? 'text-slate-300' : tone === 'past' ? 'text-slate-400' : 'text-slate-600'}`}>
                  {elsewhere && <span className="mr-auto hidden min-w-0 sm:inline-flex"><BranchTag name={elsewhere} /></span>}
                  {tone === 'today' && inMonth ? (
                    <><span className="hidden font-semibold uppercase text-indigo-600 sm:inline">Hoy</span>
                      <span className="rounded-full bg-indigo-600 px-1.5 font-bold text-white">{dayNum(d)}</span></>
                  ) : dayNum(d)}
                </div>
                {holiday && <div className="mb-0.5 flex"><HolidayTag name={holiday} /></div>}
                <div className={`flex flex-1 flex-col justify-center gap-1 ${tone === 'past' ? 'opacity-60' : ''}`}>
                  {absent && <div className="flex justify-center"><AbsenceTag /></div>}
                  {vacation && !absent && list.length === 0 && <div className="flex justify-center"><VacationTag /></div>}
                  {list.map((s) => (
                    <ShiftChip key={s.id} shift={s} types={types} showBranch={showBranch} centered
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
