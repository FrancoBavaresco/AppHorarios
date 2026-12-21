import type { CalendarShift } from '../../types/calendar'
import type { ShiftType } from '../../types/schedule'
import { addDays, hhmm } from '../../utils/dates'
import { changeNote } from './ShiftChip'

const FALLBACK = '#64748b'

/** Tramos de un turno en minutos, contados desde el inicio de `base` (un nocturno sigue al día siguiente). */
function intervals(s: CalendarShift, base: string): [number, number][] {
  const min = (t: string | null) => (t ? Number(t.slice(0, 2)) * 60 + Number(t.slice(3, 5)) : 0)
  const offset = Math.round((Date.parse(s.workDate) - Date.parse(base)) / 86_400_000) * 1440
  const start = min(s.startTime) + offset
  let end = min(s.endTime) + offset
  if (end <= start) end += 1440
  if (s.breakStart && s.breakEnd) {
    let bs = min(s.breakStart) + offset, be = min(s.breakEnd) + offset
    if (bs < start) bs += 1440
    if (be < bs) be += 1440
    return [[start, bs], [be, end]]
  }
  return [[start, end]]
}

const overlaps = (a: [number, number][], b: [number, number][]) => a.some(([s1, e1]) => b.some(([s2, e2]) => s1 < e2 && s2 < e1))

/** Compañeros que trabajan a la vez que este turno, en la misma sucursal (incluye un nocturno del día anterior). */
export function coworkersOf(s: CalendarShift, all: CalendarShift[]): CalendarShift[] {
  if (s.dayOff || !s.startTime) return []
  const mine = intervals(s, s.workDate)
  const prev = addDays(s.workDate, -1)
  const seen = new Set<number>()
  return all.filter((o) => {
    if (o.mine || o.dayOff || !o.startTime || o.branchId !== s.branchId || seen.has(o.membershipId)) return false
    if (o.workDate !== s.workDate && !(o.workDate === prev && o.overnight)) return false
    if (!overlaps(mine, intervals(o, s.workDate))) return false
    seen.add(o.membershipId)
    return true
  })
}

/** «Lara Paz» → «Lara P.» */
const shortName = (n: string) => {
  const [first, ...rest] = n.trim().split(/\s+/)
  return rest.length ? `${first} ${rest[rest.length - 1][0]}.` : first
}

interface Props {
  shift: CalendarShift
  types: Map<number, ShiftType>
  /** Turnos publicados de compañeros (para «Con …»); sin datos, no se muestra. */
  team?: CalendarShift[]
  onClick?: () => void
}

/** Turno a lo ancho para la vista semanal: horario grande, nombre del turno, sucursal y con quién coincidís. */
export default function WeekShiftCard({ shift: s, types, team, onClick }: Props) {
  const t = s.shiftTypeId ? types.get(s.shiftTypeId) : undefined
  const color = s.dayOff ? '#94a3b8' : t?.color ?? FALLBACK
  const split = !!(s.breakStart && s.breakEnd)
  const note = changeNote(s)
  const mates = team ? coworkersOf(s, team) : []
  const shown = mates.slice(0, 3)
  const Tag = onClick ? 'button' : 'div'
  return (
    <Tag type={onClick ? 'button' : undefined} onClick={onClick}
         style={{ backgroundColor: `${color}1f`, borderColor: color }}
         className={`block w-full rounded-lg border-l-[6px] px-3 py-2 text-left ${onClick ? 'hover:brightness-95' : ''}`}>
      <div className="flex flex-wrap items-baseline gap-x-3 gap-y-1">
        {s.dayOff ? (
          <span className="text-lg font-semibold italic text-slate-600">Franco</span>
        ) : (
          <span className="text-lg font-semibold tabular-nums leading-tight sm:text-xl">
            {hhmm(s.startTime)} – {split ? `${hhmm(s.breakStart)}  ·  ${hhmm(s.breakEnd)} – ` : ''}{hhmm(s.endTime)}
            {s.overnight && <span className="ml-1 inline-block whitespace-nowrap text-xs font-medium text-slate-500">(termina al día siguiente)</span>}
          </span>
        )}
        {!s.dayOff && (
          <span className="inline-flex items-center gap-1.5 text-sm font-medium text-slate-700">
            <span aria-hidden className="h-2.5 w-2.5 rounded-full" style={{ backgroundColor: color }} />
            {t?.name ?? 'Turno'}{split && !t?.name?.toLowerCase().includes('cortado') ? ' · cortado' : ''}
          </span>
        )}
        {!s.dayOff && <span className="text-sm text-slate-500">{s.hours.toLocaleString('es-AR')} h</span>}
      </div>
      <div className="mt-1 flex flex-wrap items-center gap-x-3 gap-y-0.5 text-xs text-slate-500">
        <span className="inline-flex items-center gap-1">
          <svg aria-hidden viewBox="0 0 24 24" className="h-3 w-3 fill-current"><path d="M12 2a7 7 0 0 0-7 7c0 5.25 7 13 7 13s7-7.75 7-13a7 7 0 0 0-7-7Zm0 9.5A2.5 2.5 0 1 1 12 6.5a2.5 2.5 0 0 1 0 5Z" /></svg>
          {s.branchName}
        </span>
        {mates.length > 0 && (
          <span className="inline-flex min-w-0 items-center gap-1"
                title={`Coincidís con: ${mates.map((m) => `${m.employeeName} (${hhmm(m.startTime)}–${hhmm(m.endTime)})`).join(', ')}`}>
            <svg aria-hidden viewBox="0 0 24 24" className="h-3.5 w-3.5 shrink-0 fill-current"><path d="M9 11a4 4 0 1 0 0-8 4 4 0 0 0 0 8Zm7 0a3 3 0 1 0 0-6 3 3 0 0 0 0 6ZM9 13c-3.3 0-6 1.8-6 4v2h12v-2c0-2.2-2.7-4-6-4Zm7 0c-.5 0-1 .05-1.5.14A5 5 0 0 1 17 17v2h4v-2c0-2.2-2.2-4-5-4Z" /></svg>
            <span className="truncate">Con {shown.map((m) => shortName(m.employeeName)).join(', ')}{mates.length > shown.length ? ` y ${mates.length - shown.length} más` : ''}</span>
          </span>
        )}
        {note && <span className="text-sky-700">{note}</span>}
      </div>
    </Tag>
  )
}
