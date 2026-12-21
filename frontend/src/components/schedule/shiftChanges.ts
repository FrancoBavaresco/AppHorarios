import type { AuditEntry } from '../../types/schedule'

/**
 * Cambios por turno a partir del historial del calendario. Solo se registra lo que pasa después de publicar
 * (en borrador los cambios son libres), así que un turno con cambios es uno que se tocó ya publicado.
 */
export interface ShiftChange {
  at: string
  action: string
  actorName: string | null
  before: string | null
  after: string | null
}

export interface ChangeIndex {
  /** Por turno, del más nuevo al más viejo. */
  byShift: Map<number, ShiftChange[]>
  /** Turnos quitados, por celda (`membershipId|fecha`; vacantes con `v`). */
  removed: Map<string, ShiftChange[]>
}

const SHIFT_ACTIONS = new Set(['SHIFT_CREATED', 'SHIFT_UPDATED', 'SHIFT_DELETED', 'SHIFT_SWAPPED'])

export const removedKey = (membershipId: number | null, date: string) => `${membershipId ?? 'v'}|${date}`

export function indexChanges(entries: AuditEntry[]): ChangeIndex {
  const byShift = new Map<number, ShiftChange[]>()
  const removed = new Map<string, ShiftChange[]>()
  for (const e of entries) {
    if (!SHIFT_ACTIONS.has(e.action) || !e.details) continue
    let d: Record<string, unknown>
    try { d = JSON.parse(e.details) } catch { continue }
    if (typeof d.shiftId !== 'number') continue
    const c: ShiftChange = {
      at: e.at, action: e.action, actorName: e.actorName,
      before: typeof d.before === 'string' ? d.before : null, after: typeof d.after === 'string' ? d.after : null,
    }
    byShift.set(d.shiftId, [...(byShift.get(d.shiftId) ?? []), c])
    if (e.action === 'SHIFT_DELETED' && typeof d.date === 'string') {
      const k = removedKey(typeof d.membershipId === 'number' ? d.membershipId : null, d.date)
      removed.set(k, [...(removed.get(k) ?? []), c])
    }
  }
  return { byShift, removed }
}

export const CHANGE_LABEL: Record<string, string> = {
  SHIFT_CREATED: 'Agregado', SHIFT_UPDATED: 'Modificado', SHIFT_DELETED: 'Quitado', SHIFT_SWAPPED: 'Intercambiado',
}

const fmt = new Intl.DateTimeFormat('es-AR', { day: '2-digit', month: '2-digit', hour: '2-digit', minute: '2-digit', hour12: false })
const timeFmt = new Intl.DateTimeFormat('es-AR', { hour: '2-digit', minute: '2-digit', hour12: false })
/** «21/12 14:32» */
export const when = (iso: string) => fmt.format(new Date(iso)).replace(',', '')

/** Una línea para el globito de la celda: «Último cambio: Marta · 21/12 14:32 · 3 cambios». */
export function changeTooltip(list: ShiftChange[]) {
  const last = list[0]
  return `Último cambio: ${last.actorName ?? 'alguien'} · ${when(last.at)}${list.length > 1 ? ` · ${list.length} cambios` : ''}`
}

/** Solo lo que cambió entre antes y después («06:00–14:00 → 07:00–15:00»), sin repetir nombre ni día. */
export function diff(before: string | null, after: string | null) {
  if (!before || !after) return after ?? before ?? null
  const a = before.split(' · '), b = after.split(' · ')
  const idx = Array.from({ length: Math.max(a.length, b.length) }, (_, i) => i).filter((i) => a[i] !== b[i])
  if (idx.length === 0) return null
  return `${idx.map((i) => a[i] ?? '—').join(' · ')} → ${idx.map((i) => b[i] ?? '—').join(' · ')}`
}

export interface ChangeGroup { actorName: string | null; items: ShiftChange[] }

/** Junta los cambios seguidos de la misma persona con menos de 15 minutos entre uno y otro. */
export function groupChanges(list: ShiftChange[]): ChangeGroup[] {
  const groups: ChangeGroup[] = []
  for (const c of list) {
    const g = groups[groups.length - 1]
    const prev = g?.items[g.items.length - 1]
    if (g && g.actorName === c.actorName && Math.abs(new Date(prev.at).getTime() - new Date(c.at).getTime()) <= 15 * 60_000) g.items.push(c)
    else groups.push({ actorName: c.actorName, items: [c] })
  }
  return groups
}

/** «entre 14:30 y 14:40 del 21/12» para un grupo (los ítems van del más nuevo al más viejo). */
export function groupSpan(g: ChangeGroup) {
  const first = new Date(g.items[g.items.length - 1].at), last = new Date(g.items[0].at)
  const day = when(g.items[0].at).split(' ')[0]
  const [a, b] = [timeFmt.format(first), timeFmt.format(last)]
  return a === b ? `a las ${a} del ${day}` : `entre ${a} y ${b} del ${day}`
}
