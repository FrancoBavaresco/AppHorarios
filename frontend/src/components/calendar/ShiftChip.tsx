import type { CalendarShift } from '../../types/calendar'
import type { ShiftType } from '../../types/schedule'
import { timeRange } from '../../utils/dates'

const FALLBACK = '#64748b'

interface Props {
  shift: CalendarShift
  types: Map<number, ShiftType>
  showName?: boolean
  showBranch?: boolean
  onClick?: () => void
}

const changedFmt = new Intl.DateTimeFormat('es-AR', { day: '2-digit', month: '2-digit', hour: '2-digit', minute: '2-digit', hour12: false })

/** «Modificado el 21/12 a las 14:32» (sin quién: el detalle lo ven los encargados). */
export function changeNote(s: CalendarShift) {
  if (s.status !== 'MODIFIED' && s.status !== 'SWAPPED') return null
  const what = s.status === 'SWAPPED' ? 'Intercambiado' : 'Modificado'
  if (!s.modifiedAt) return `${what} después de publicarse`
  const [d, t] = changedFmt.format(new Date(s.modifiedAt)).split(', ')
  return `${what} el ${d} a las ${t}`
}

/** Turno con el color de su tipo; los francos se distinguen y los intercambiados se marcan. */
export default function ShiftChip({ shift: s, types, showName = false, showBranch = false, onClick }: Props) {
  const t = s.shiftTypeId ? types.get(s.shiftTypeId) : undefined
  const color = s.dayOff ? '#94a3b8' : t?.color ?? FALLBACK
  const label = s.dayOff ? 'Franco' : timeRange(s, '⁺')
  const note = changeNote(s)
  const tag = s.status === 'SWAPPED' ? 'intercambiado' : s.status === 'MODIFIED' ? 'modificado' : null
  const Tag = onClick ? 'button' : 'div'
  return (
    <Tag type={onClick ? 'button' : undefined} onClick={onClick}
         title={`${s.employeeName}: ${label}${t ? ` · ${t.name}` : ''} · ${s.branchName}${s.notes ? ` · ${s.notes}` : ''}${note ? `\n${note}` : ''}`}
         style={{ backgroundColor: `${color}22`, borderColor: color }}
         className={`relative block w-full rounded border-l-4 px-1.5 py-0.5 text-left text-xs leading-tight ${onClick ? 'hover:brightness-95' : ''} ${s.dayOff ? 'italic text-slate-600' : ''}`}>
      {showName && <span className="block truncate font-medium">{s.employeeName}</span>}
      <span className="block font-semibold">{label}</span>
      {(showBranch || tag) && (
        <span className="block truncate text-[10px] text-slate-500">{[showBranch ? s.branchName : null, tag].filter(Boolean).join(' · ')}</span>
      )}
    </Tag>
  )
}
