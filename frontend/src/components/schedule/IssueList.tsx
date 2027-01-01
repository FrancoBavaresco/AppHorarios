import { useState } from 'react'
import { Link } from 'react-router-dom'
import type { Issue } from '../../types/schedule'
import { shortDate, weekdayShort } from '../../utils/dates'
import { issueCounts, issueKind } from './issueKinds'

/** Botones para filtrar alertas por causa (con la cantidad de cada una). `value` null = todas. */
export function IssueFilter({ issues, value, onChange }: { issues: Issue[]; value: string | null; onChange: (code: string | null) => void }) {
  return (
    <div className="flex flex-wrap gap-1.5" role="group" aria-label="Filtrar alertas por causa">
      <button type="button" onClick={() => onChange(null)} aria-pressed={value === null}
              className={`rounded-full px-2.5 py-1 text-xs font-medium ring-1 max-sm:min-h-10 max-sm:px-3 ${value === null ? 'bg-indigo-600 text-white ring-indigo-600' : 'text-slate-600 ring-slate-300 hover:bg-slate-50'}`}>
        Todas ({issues.length})
      </button>
      {issueCounts(issues).map(([code, n]) => {
        const k = issueKind(code)
        const on = value === code
        return (
          <button key={code} type="button" onClick={() => onChange(on ? null : code)} aria-pressed={on}
                  className={`inline-flex items-center gap-1.5 rounded-full px-2.5 py-1 text-xs font-medium ring-1 max-sm:min-h-10 max-sm:px-3 ${k.tag} ${on ? 'ring-2 ring-offset-1 ring-offset-surface' : value ? 'opacity-50' : ''}`}>
            <span aria-hidden className={`h-2 w-2 rounded-full ${k.dot}`} />{k.label} ({n})
          </button>
        )
      })}
    </div>
  )
}

/** Una alerta: etiqueta y borde con el color de la causa; opcionalmente, el día al costado. */
export function IssueItem({ issue: i, showDate = false }: { issue: Issue; showDate?: boolean }) {
  const kind = issueKind(i.code)
  return (
    <li className={`flex flex-wrap items-center gap-x-2 gap-y-1 rounded-lg border border-l-4 border-slate-200 bg-surface px-3 py-2 text-sm ${kind.bar}`}>
      {showDate && (
        <span className="w-14 shrink-0 text-xs font-medium tabular-nums text-slate-500">
          {i.date ? <><span className="uppercase">{weekdayShort(i.date)}</span> {shortDate(i.date)}</> : '—'}
        </span>
      )}
      <span className={`shrink-0 rounded px-1.5 py-0.5 text-[11px] font-semibold ring-1 ${kind.tag}`}>{kind.label}</span>
      {i.severity === 'ERROR' && <span className="text-xs font-semibold text-red-600">Error</span>}
      <span className="min-w-0 flex-1 max-sm:basis-full">{i.message}</span>
    </li>
  )
}

/**
 * Causas que se repiten día tras día: tres o más de la misma persona (o de la sucursal) van en un solo renglón.
 * El nombre sale del propio mensaje («Ana Prueba trabaja sin compañeros el …»).
 */
const REPEATED: Record<string, (first: Issue, days: number, total: number) => string> = {
  ALONE: (i, n) => `${i.message.split(' trabaja sin compañeros')[0]} trabaja sin compañeros ${plural(n)}`,
  UNDERSTAFFED: (_, n) => `Hay menos gente que el mínimo ${plural(n)}`,
  OUT_OF_HOURS: (i, _days, total) => `${total} ${i.membershipId == null ? 'turnos vacantes' : `turnos de ${i.message.match(/^El turno de (.+) del \d\d\/\d\d \(/)?.[1] ?? 'una persona'}`} quedan fuera del horario del local`,
  VACANT_SHIFT: (_, _days, total) => `Hay ${total} turnos vacantes sin cubrir`,
  NO_COVERAGE: (_, n) => `Hay ${plural(n)} sin personal asignado`,
}
const plural = (n: number) => (n === 1 ? 'un día' : `${n} días`)

function groupRepeated(issues: Issue[]): Issue[][] {
  const groups = new Map<string, Issue[]>()
  issues.forEach((i, k) => {
    const key = REPEATED[i.code] ? `${i.code}|${i.membershipId}` : `#${k}`
    const g = groups.get(key)
    if (g) g.push(i)
    else groups.set(key, [i])
  })
  return [...groups.values()].flatMap((g) => (g.length >= 3 ? [g] : g.map((i) => [i])))
}

/** Varias alertas iguales de distintos días en un renglón, con el detalle desplegable. */
function RepeatedIssue({ list }: { list: Issue[] }) {
  const [open, setOpen] = useState(false)
  const kind = issueKind(list[0].code)
  const days = [...new Set(list.map((i) => i.date).filter((d): d is string => !!d))].sort()
  const range = days.length > 1 ? `, entre el ${shortDate(days[0])} y el ${shortDate(days[days.length - 1])}` : ''
  return (
    <li className={`rounded-lg border border-l-4 border-slate-200 bg-surface px-3 py-2 text-sm ${kind.bar}`}>
      <div className="flex flex-wrap items-center gap-x-2 gap-y-1">
        <span className={`shrink-0 rounded px-1.5 py-0.5 text-[11px] font-semibold ring-1 ${kind.tag}`}>{kind.label}</span>
        <span className="min-w-0 flex-1 max-sm:basis-full">{REPEATED[list[0].code](list[0], days.length, list.length)}{range}.</span>
        <button type="button" onClick={() => setOpen(!open)} aria-expanded={open} className="shrink-0 font-medium link">{open ? 'Ocultar detalle' : 'Ver detalle'}</button>
      </div>
      {open && (
        <div className="mt-2 border-t border-slate-100 pt-2 text-slate-600">
          {(list[0].code === 'ALONE' || list[0].code === 'UNDERSTAFFED') && (
            <p className="mb-2">¿Está bien así? El mínimo de personas se cambia en <Link to="/branches" className="font-medium link">Sucursales</Link>, con «Editar».</p>
          )}
          <ul className="space-y-1">{list.map((i, k) => <li key={k}>{i.message}</li>)}</ul>
        </div>
      )}
    </li>
  )
}

/** Lista de alertas; con `limit`, muestra las primeras y un botón para ver el resto. */
export function IssueList({ issues, showDate = false, limit }: { issues: Issue[]; showDate?: boolean; limit?: number }) {
  const [all, setAll] = useState(false)
  const groups = groupRepeated(issues)
  const visible = limit && !all ? groups.slice(0, limit) : groups
  return (
    <>
      <ul className="space-y-2">
        {visible.map((g) => (g.length > 1
          ? <RepeatedIssue key={`${g[0].code}|${g[0].membershipId}`} list={g} />
          : <IssueItem key={`${g[0].code}|${g[0].membershipId}|${g[0].message}`} issue={g[0]} showDate={showDate} />))}
      </ul>
      {limit != null && groups.length > limit && (
        <button type="button" onClick={() => setAll(!all)} className="mt-2 text-sm font-medium link">
          {all ? 'Ver menos' : `Ver ${groups.length - limit} más`}
        </button>
      )}
    </>
  )
}
