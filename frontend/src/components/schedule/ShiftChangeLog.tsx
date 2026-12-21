import { useState } from 'react'
import { CHANGE_LABEL, diff, groupChanges, groupSpan, when, type ChangeGroup, type ShiftChange } from './shiftChanges'

/**
 * Cambios de un turno en poco espacio: se ve el último; el resto se despliega como línea de tiempo.
 * Los cambios seguidos de la misma persona (menos de 15 min entre uno y otro) se muestran juntos.
 */
export default function ShiftChangeLog({ list }: { list: ShiftChange[] }) {
  const [open, setOpen] = useState(false)
  const groups = groupChanges(list)
  const rest = groups.slice(1)
  const more = rest.reduce((n, g) => n + g.items.length, 0)
  return (
    <section aria-label="Cambios del turno" className="rounded-lg border border-slate-200 px-3 py-2 text-sm">
      <p className="mb-1 text-xs font-semibold uppercase tracking-wide text-slate-500">Cambios después de publicar</p>
      <Group g={groups[0]} />
      {more > 0 && (
        <>
          <button type="button" onClick={() => setOpen(!open)} aria-expanded={open}
                  className="mt-1 text-xs font-medium text-indigo-600 hover:underline">
            {open ? 'Ocultar' : `Ver ${more} ${more === 1 ? 'cambio' : 'cambios'} más`}
          </button>
          {open && (
            <ol className="mt-2 space-y-2 border-l border-slate-200 pl-3">
              {rest.map((g, i) => <li key={i}><Group g={g} /></li>)}
            </ol>
          )}
        </>
      )}
    </section>
  )
}

function Group({ g }: { g: ChangeGroup }) {
  const [open, setOpen] = useState(false)
  const who = g.actorName ?? 'Alguien'
  if (g.items.length === 1) {
    const c = g.items[0]
    const detail = c.action === 'SHIFT_UPDATED' || c.action === 'SHIFT_SWAPPED' ? diff(c.before, c.after) : null
    return (
      <div>
        <p><span className="font-medium">{CHANGE_LABEL[c.action] ?? c.action}</span> <span className="text-slate-500">· {who} · {when(c.at)}</span></p>
        {detail && <p className="text-xs text-slate-600">{detail}</p>}
      </div>
    )
  }
  return (
    <div>
      <p><span className="font-medium">{who} hizo {g.items.length} cambios</span> <span className="text-slate-500">· {groupSpan(g)}</span>
        <button type="button" onClick={() => setOpen(!open)} aria-expanded={open} className="ml-2 text-xs text-indigo-600 hover:underline">{open ? 'ocultar' : 'detalle'}</button></p>
      {open && (
        <ul className="mt-1 space-y-0.5 text-xs text-slate-600">
          {g.items.map((c, i) => (
            <li key={i}>{when(c.at).split(' ')[1]} · {CHANGE_LABEL[c.action] ?? c.action}{(c.action === 'SHIFT_UPDATED' || c.action === 'SHIFT_SWAPPED') && diff(c.before, c.after) ? `: ${diff(c.before, c.after)}` : ''}</li>
          ))}
        </ul>
      )}
    </div>
  )
}
