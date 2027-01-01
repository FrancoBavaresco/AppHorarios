import type { Issue } from '../../types/schedule'

/**
 * Alertas de planificación agrupadas por causa: cada una con su color y su etiqueta, igual en la lista,
 * en el filtro y en el puntito de la celda. Las clases van escritas completas para que Tailwind las genere.
 */
export interface IssueKind { label: string; tag: string; dot: string; bar: string }

export const ISSUE_KINDS: Record<string, IssueKind> = {
  INACTIVE_EMPLOYEE: { label: 'Empleado de baja', tag: 'bg-red-50 text-red-700 ring-red-200', dot: 'bg-red-500', bar: 'border-l-red-500' },
  VACATION_SHIFT: { label: 'Turno en vacaciones', tag: 'bg-vacation text-vacation-text ring-vacation-bar/40', dot: 'bg-vacation-bar', bar: 'border-l-vacation-bar' },
  ABSENCE_SHIFT: { label: 'Turno de un ausente', tag: 'bg-absence text-absence-text ring-absence-bar/40', dot: 'bg-absence-bar', bar: 'border-l-absence-bar' },
  OUT_OF_HOURS: { label: 'Fuera de horario', tag: 'bg-amber-50 text-amber-800 ring-amber-200', dot: 'bg-amber-500', bar: 'border-l-amber-500' },
  ALONE: { label: 'Una sola persona', tag: 'bg-violet-50 text-violet-700 ring-violet-200', dot: 'bg-violet-500', bar: 'border-l-violet-500' },
  UNDERSTAFFED: { label: 'Falta gente', tag: 'bg-violet-50 text-violet-700 ring-violet-200', dot: 'bg-violet-500', bar: 'border-l-violet-500' },
  TOO_MANY_DAYS: { label: 'Falta de franco', tag: 'bg-orange-50 text-orange-700 ring-orange-200', dot: 'bg-orange-500', bar: 'border-l-orange-500' },
  SHORT_REST: { label: 'Poco descanso', tag: 'bg-teal-50 text-teal-700 ring-teal-200', dot: 'bg-teal-500', bar: 'border-l-teal-500' },
  WEEKLY_HOURS: { label: 'Horas de más', tag: 'bg-sky-50 text-sky-700 ring-sky-200', dot: 'bg-sky-500', bar: 'border-l-sky-500' },
  VACANT_SHIFT: { label: 'Vacante sin cubrir', tag: 'bg-pink-50 text-pink-700 ring-pink-200', dot: 'bg-pink-500', bar: 'border-l-pink-500' },
  NO_COVERAGE: { label: 'Día sin personal', tag: 'bg-slate-100 text-slate-600 ring-slate-300', dot: 'bg-slate-400', bar: 'border-l-slate-400' },
}
const OTHER: IssueKind = { label: 'Otra', tag: 'bg-amber-50 text-amber-800 ring-amber-200', dot: 'bg-amber-500', bar: 'border-l-amber-500' }

export const issueKind = (code: string) => ISSUE_KINDS[code] ?? OTHER

/** Causas presentes, en el orden de ISSUE_KINDS, con su cantidad. */
export function issueCounts(issues: Issue[]): [string, number][] {
  const n = new Map<string, number>()
  for (const i of issues) n.set(i.code, (n.get(i.code) ?? 0) + 1)
  const order = Object.keys(ISSUE_KINDS)
  return [...n.entries()].sort((a, b) => (order.indexOf(a[0]) + 1 || 99) - (order.indexOf(b[0]) + 1 || 99))
}
