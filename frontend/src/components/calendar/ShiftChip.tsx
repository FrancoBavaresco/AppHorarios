import type { CalendarShift } from '../../types/calendar'
import type { ShiftType } from '../../types/schedule'
import { timeRange } from '../../utils/dates'

const FALLBACK = '#64748b'

interface Props {
  shift: CalendarShift
  types: Map<number, ShiftType>
  showName?: boolean
  showBranch?: boolean
  /** Para la celda del calendario mensual: centrado y, si la celda es angosta, entrada y salida en dos renglones. */
  centered?: boolean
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

/** «07:00–15:00» (o los dos tramos de un cortado): en una celda angosta, cada horario en su renglón y sin guion. */
function Times({ text }: { text: string }) {
  return (
    <>
      {text.split(' / ').map((range, i) => {
        const [from, to] = range.split('–')
        return (
          <span key={i} className="block">
            <span className="whitespace-nowrap @max-[5.5rem]:block">{from}</span>
            {to != null && <><span className="@max-[5.5rem]:hidden">–</span><span className="whitespace-nowrap @max-[5.5rem]:block">{to}</span></>}
          </span>
        )
      })}
    </>
  )
}

/** Turno con el color de su tipo; los francos se distinguen y los intercambiados se marcan. */
export default function ShiftChip({ shift: s, types, showName = false, showBranch = false, centered = false, onClick }: Props) {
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
         className={`relative block w-full rounded border-l-4 text-xs leading-tight ${centered ? 'px-1 py-1 text-center' : 'px-1.5 py-0.5 text-left'} ${onClick ? 'hover:brightness-95' : ''} ${s.dayOff ? `italic text-slate-600 ${centered ? '@max-[3.5rem]:px-0 @max-[3.5rem]:text-[10px]' : ''}` : ''}`}>
      {showName && <span className="block truncate font-medium">{s.employeeName}</span>}
      <span className="block font-semibold tabular-nums">{centered && !s.dayOff ? <Times text={label} /> : label}</span>
      {(showBranch || tag) && (
        <span className={`block truncate text-[10px] text-slate-500 ${centered ? 'mt-0.5 @max-[5.5rem]:hidden' : ''}`}>{[showBranch ? s.branchName : null, tag].filter(Boolean).join(' · ')}</span>
      )}
    </Tag>
  )
}
