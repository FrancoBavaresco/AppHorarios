import { useState } from 'react'
import type { Issue } from '../../types/schedule'
import { shortDate, weekdayShort } from '../../utils/dates'
import { issueCounts, issueKind } from './issueKinds'

/** Botones para filtrar alertas por causa (con la cantidad de cada una). `value` null = todas. */
export function IssueFilter({ issues, value, onChange }: { issues: Issue[]; value: string | null; onChange: (code: string | null) => void }) {
  return (
    <div className="flex flex-wrap gap-1.5" role="group" aria-label="Filtrar alertas por causa">
      <button type="button" onClick={() => onChange(null)} aria-pressed={value === null}
              className={`rounded-full px-2.5 py-1 text-xs font-medium ring-1 ${value === null ? 'bg-indigo-600 text-white ring-indigo-600' : 'text-slate-600 ring-slate-300 hover:bg-slate-50'}`}>
        Todas ({issues.length})
      </button>
      {issueCounts(issues).map(([code, n]) => {
        const k = issueKind(code)
        const on = value === code
        return (
          <button key={code} type="button" onClick={() => onChange(on ? null : code)} aria-pressed={on}
                  className={`inline-flex items-center gap-1.5 rounded-full px-2.5 py-1 text-xs font-medium ring-1 ${k.tag} ${on ? 'ring-2 ring-offset-1 ring-offset-surface' : value ? 'opacity-50' : ''}`}>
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
      <span className="min-w-0 flex-1">{i.message}</span>
    </li>
  )
}

/** Lista de alertas; con `limit`, muestra las primeras y un botón para ver el resto. */
export function IssueList({ issues, showDate = false, limit }: { issues: Issue[]; showDate?: boolean; limit?: number }) {
  const [all, setAll] = useState(false)
  const visible = limit && !all ? issues.slice(0, limit) : issues
  return (
    <>
      <ul className="space-y-2">
        {visible.map((i, k) => <IssueItem key={k} issue={i} showDate={showDate} />)}
      </ul>
      {limit != null && issues.length > limit && (
        <button type="button" onClick={() => setAll(!all)} className="mt-2 text-sm font-medium text-indigo-600 hover:underline">
          {all ? 'Ver menos' : `Ver ${issues.length - limit} más`}
        </button>
      )}
    </>
  )
}
