import { useState } from 'react'
import { Link } from 'react-router-dom'
import type { DashboardEvent, EventSeverity } from '../../types/dashboard'
import { addDays, shortDate, weekdayShort } from '../../utils/dates'
import { issueKind } from '../schedule/issueKinds'
import { Icon, type IconName } from './icons'
import { Panel, StatusPill } from './Panel'

/** Eventos propios del inicio (los demás códigos son alertas de planificación, con su etiqueta en issueKinds). */
const EXTRA_LABELS: Record<string, string> = {
  VACATION: 'Vacaciones', ABSENCE: 'Ausencia', UNPUBLISHED: 'Sin publicar', NO_SCHEDULE: 'Sin calendario', PROFILE_INCOMPLETE: 'Ficha incompleta',
}
const label = (kind: string) => EXTRA_LABELS[kind] ?? issueKind(kind).label

/** Texto al juntar varias del mismo tipo y sucursal. */
const GROUP_TEXT: Record<string, (n: number) => string> = {
  NO_COVERAGE: (n) => `${n} días sin personal asignado`,
  VACANT_SHIFT: (n) => `${n} turnos vacantes sin cubrir`,
  WEEKLY_HOURS: (n) => `${n} avisos de horas semanales de más`,
  ALONE: (n) => `${n} franjas con una sola persona trabajando`,
  UNDERSTAFFED: (n) => `${n} franjas con menos gente que el mínimo`,
  SHORT_REST: (n) => `${n} avisos de poco descanso entre turnos`,
  TOO_MANY_DAYS: (n) => `${n} avisos de días seguidos sin franco`,
  VACATION_SHIFT: (n) => `${n} turnos asignados durante vacaciones`,
  OUT_OF_HOURS: (n) => `${n} turnos fuera del horario del local`,
  ABSENCE_SHIFT: (n) => `${n} turnos de personas ausentes`,
  PROFILE_INCOMPLETE: (n) => `${n} fichas sin horas semanales pactadas`,
}

const SEVERITY: Record<EventSeverity, { bar: string; icon: IconName; iconCls: string; name: string }> = {
  ERROR: { bar: 'border-l-red-500', icon: 'alert', iconCls: 'text-red-600', name: 'Crítica' },
  WARNING: { bar: 'border-l-amber-500', icon: 'alert', iconCls: 'text-amber-600', name: 'Aviso' },
  INFO: { bar: 'border-l-sky-500', icon: 'info', iconCls: 'text-sky-600', name: 'Información' },
}

interface Item { key: string; first: DashboardEvent; events: DashboardEvent[] }

/** Junta las alertas repetidas (tres o más del mismo tipo en la misma sucursal) en un solo renglón desplegable. */
function group(events: DashboardEvent[]): Item[] {
  const byKey = new Map<string, DashboardEvent[]>()
  for (const e of events) {
    const k = e.kind === 'VACATION' || !GROUP_TEXT[e.kind] ? `${e.kind}|${e.branchId}|${e.date}|${e.message}` : `${e.kind}|${e.branchId}`
    byKey.set(k, [...(byKey.get(k) ?? []), e])
  }
  const items: Item[] = []
  for (const [key, list] of byKey) {
    if (list.length >= 3) items.push({ key, first: list[0], events: list })
    else list.forEach((e, i) => items.push({ key: `${key}#${i}`, first: e, events: [e] }))
  }
  return items.sort((a, b) => (a.first.date ?? '9999').localeCompare(b.first.date ?? '9999'))
}

function dayHeading(date: string | null, today: string) {
  if (!date) return 'Sin fecha'
  if (date === today) return 'Hoy'
  if (date === addDays(today, 1)) return 'Mañana'
  return `${weekdayShort(date)} ${shortDate(date)}`
}

function linkOf(e: DashboardEvent): string | null {
  if (e.kind === 'VACATION') return '/vacations'
  if (e.kind === 'PROFILE_INCOMPLETE') return '/employees'
  if (e.scheduleId) return `/schedules/${e.scheduleId}`
  if (e.branchId) return `/branches/${e.branchId}`
  return null
}

function EventRow({ item, showBranch }: { item: Item; showBranch: boolean }) {
  const [open, setOpen] = useState(false)
  const e = item.first
  const many = item.events.length > 1
  const vacation = e.kind === 'VACATION', absence = e.kind === 'ABSENCE'
  const sev = SEVERITY[e.severity]
  const to = linkOf(e)
  const last = item.events[item.events.length - 1]
  const text = many
    ? `${GROUP_TEXT[e.kind](item.events.length)}${e.date && last.date && last.date !== e.date ? ` (del ${shortDate(e.date)} al ${shortDate(last.date)})` : ''}`
    : (vacation || absence) && e.endDate && e.endDate !== e.date ? `${e.message} hasta el ${shortDate(e.endDate)}` : e.message

  return (
    <li className={`rounded-lg border border-l-4 border-slate-200 bg-surface px-3 py-2.5 ${vacation ? 'border-l-vacation-bar' : absence ? 'border-l-absence-bar' : sev.bar}`}>
      <div className="flex items-start gap-2.5">
        <Icon name={vacation ? 'sun' : sev.icon} className={`mt-0.5 h-4 w-4 ${vacation ? 'text-vacation-bar' : sev.iconCls}`} />
        <div className="min-w-0 flex-1">
          <p className="text-sm text-slate-800">{text}</p>
          <div className="mt-1 flex flex-wrap items-center gap-x-2 gap-y-1 text-xs text-slate-500">
            <span className="font-medium">{label(e.kind)}</span>
            {!vacation && <span className="sr-only">· {sev.name}</span>}
            {showBranch && e.branchName && <span>· {e.branchName}</span>}
            {many && (
              <button type="button" onClick={() => setOpen((v) => !v)} aria-expanded={open} className="font-medium link">
                {open ? 'Ocultar detalle' : 'Ver detalle'}
              </button>
            )}
          </div>
          {open && (
            <ul className="mt-2 space-y-1 border-t border-slate-100 pt-2 text-xs text-slate-600">
              {item.events.map((x, i) => <li key={i}>{x.message}</li>)}
            </ul>
          )}
        </div>
        {to && <Link to={to} className="shrink-0 text-xs font-medium link">Ir</Link>}
      </div>
    </li>
  )
}

const INITIAL = 8

/** Próximos eventos y alertas del período, desde hoy, en orden de fecha y con su gravedad. */
export default function EventsTimeline({ events, today, showBranch }: { events: DashboardEvent[]; today: string; showBranch: boolean }) {
  const [all, setAll] = useState(false)
  const items = group(events)
  const shown = all ? items : items.slice(0, INITIAL)
  const count = (s: EventSeverity) => events.filter((e) => e.severity === s && e.kind !== 'VACATION').length
  const errors = count('ERROR'), warnings = count('WARNING')
  const vacations = events.filter((e) => e.kind === 'VACATION').length

  // Agrupado por día, manteniendo el orden
  const days: [string, Item[]][] = []
  for (const it of shown) {
    const h = dayHeading(it.first.date, today)
    if (days.length && days[days.length - 1][0] === h) days[days.length - 1][1].push(it)
    else days.push([h, [it]])
  }

  return (
    <Panel title="Próximos eventos y alertas" subtitle="Desde hoy hasta el fin del período" link="/alerts" linkLabel="Todas las alertas">
      {events.length === 0 ? (
        <p className="flex items-center gap-2 text-sm text-slate-500">
          <Icon name="check" className="h-4 w-4 text-emerald-600" />Sin alertas ni eventos para lo que queda del período.
        </p>
      ) : (
        <>
          <div className="mb-4 flex flex-wrap gap-1.5">
            {errors > 0 && <StatusPill tone="bad">{errors} {errors === 1 ? 'crítica' : 'críticas'}</StatusPill>}
            {warnings > 0 && <StatusPill tone="warn">{warnings} {warnings === 1 ? 'aviso' : 'avisos'}</StatusPill>}
            {count('INFO') > 0 && <StatusPill tone="neutral">{count('INFO')} {count('INFO') === 1 ? 'informativa' : 'informativas'}</StatusPill>}
            {vacations > 0 && <StatusPill tone="neutral">{vacations} {vacations === 1 ? 'persona' : 'personas'} de vacaciones</StatusPill>}
          </div>
          <ol className="space-y-4">
            {days.map(([heading, list]) => (
              <li key={heading}>
                <h3 className="mb-2 text-xs font-semibold uppercase tracking-wide text-slate-500">{heading}</h3>
                <ul className="space-y-2">{list.map((it) => <EventRow key={it.key} item={it} showBranch={showBranch} />)}</ul>
              </li>
            ))}
          </ol>
          {items.length > INITIAL && (
            <button type="button" onClick={() => setAll((v) => !v)} className="mt-3 text-sm font-medium link">
              {all ? 'Mostrar menos' : `Mostrar ${items.length - INITIAL} más`}
            </button>
          )}
        </>
      )}
    </Panel>
  )
}
