import type { CalendarShift } from '../../types/calendar'
import type { ShiftType } from '../../types/schedule'
import { hhmm } from '../../utils/dates'

const FALLBACK = '#64748b'

interface Props {
  shift: CalendarShift
  types: Map<number, ShiftType>
  showName?: boolean
  showBranch?: boolean
  onClick?: () => void
}

/** Turno con el color de su tipo; los francos se distinguen y los intercambiados se marcan. */
export default function ShiftChip({ shift: s, types, showName = false, showBranch = false, onClick }: Props) {
  const t = s.shiftTypeId ? types.get(s.shiftTypeId) : undefined
  const color = s.dayOff ? '#94a3b8' : t?.color ?? FALLBACK
  const label = s.dayOff ? 'Franco' : `${hhmm(s.startTime)}–${hhmm(s.endTime)}${s.overnight ? '⁺' : ''}`
  const tag = s.status === 'SWAPPED' ? 'intercambiado' : s.status === 'MODIFIED' ? 'modificado' : null
  const Tag = onClick ? 'button' : 'div'
  return (
    <Tag type={onClick ? 'button' : undefined} onClick={onClick}
         title={`${s.employeeName}: ${label}${t ? ` · ${t.name}` : ''} · ${s.branchName}${tag ? ` · ${tag}` : ''}${s.notes ? ` · ${s.notes}` : ''}`}
         style={{ backgroundColor: `${color}22`, borderColor: color }}
         className={`block w-full rounded border-l-4 px-1.5 py-0.5 text-left text-xs leading-tight ${onClick ? 'hover:brightness-95' : ''} ${s.dayOff ? 'italic text-slate-600' : ''}`}>
      {showName && <span className="block truncate font-medium">{s.employeeName}</span>}
      <span className="block font-semibold">{label}</span>
      {(showBranch || tag) && (
        <span className="block truncate text-[10px] text-slate-500">{[showBranch ? s.branchName : null, tag].filter(Boolean).join(' · ')}</span>
      )}
    </Tag>
  )
}
