import { useCallback, useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { absencesApi } from '../../services/absences'
import { swapsApi } from '../../services/calendar'
import { employeesApi } from '../../services/employees'
import { overtimeApi } from '../../services/hours'
import { joinAdminApi, type JoinRequestItem } from '../../services/join'
import { vacationsApi } from '../../services/vacations'
import type { Absence } from '../../types/absence'
import type { Swap } from '../../types/calendar'
import type { DashboardPending } from '../../types/dashboard'
import type { Employee } from '../../types/employee'
import type { Overtime } from '../../types/hours'
import type { Vacation } from '../../types/vacation'
import { formatDateTime, fullName } from '../../utils/format'
import AbsenceItem from '../absence/AbsenceItem'
import OvertimeList from '../hours/OvertimeList'
import SwapCard from '../SwapCard'
import { Alert } from '../ui'
import VacationItem from '../vacation/VacationItem'
import { Icon, type IconName } from './icons'
import { Panel, Skeleton } from './Panel'

type Category = 'absences' | 'swaps' | 'vacations' | 'overtime' | 'invitations' | 'joinRequests'

const CATEGORIES: { key: Category; icon: IconName; label: string; hint: string; to: string; toLabel: string }[] = [
  { key: 'absences', icon: 'alert', label: 'Avisos de ausencia', hint: 'Personas que avisaron que no van', to: '/absences', toLabel: 'Ver ausencias' },
  { key: 'swaps', icon: 'swap', label: 'Cambios de horario', hint: 'Intercambios aceptados por el compañero', to: '/swaps', toLabel: 'Ver intercambios' },
  { key: 'vacations', icon: 'sun', label: 'Vacaciones', hint: 'Pedidos esperando respuesta', to: '/vacations', toLabel: 'Ver vacaciones' },
  { key: 'overtime', icon: 'clock', label: 'Horas extras', hint: 'Horas pedidas por el personal', to: '/hours', toLabel: 'Ver horas' },
  { key: 'invitations', icon: 'mail', label: 'Invitaciones', hint: 'Personas que todavía no aceptaron', to: '/employees', toLabel: 'Ver empleados' },
  { key: 'joinRequests', icon: 'userPlus', label: 'Pedidos para sumarse', hint: 'Llegaron con el link de la empresa', to: '/employees', toLabel: 'Revisar en Empleados' },
]

/** Cuántos ítems se muestran en el panel; el resto, en la página de cada sección. */
const SHOWN = 3

/**
 * Centro de solicitudes: cuántas hay por tipo y, del tipo elegido, las primeras con sus acciones de siempre
 * (los mismos componentes y endpoints que las páginas de Intercambios y Vacaciones).
 */
export default function PendingCenter({ pending, branchId, branchName, onChanged }: {
  pending: DashboardPending
  branchId: number | null
  branchName: string | null
  onChanged: () => void
}) {
  const first = CATEGORIES.find((c) => pending[c.key] > 0)?.key ?? 'swaps'
  const [chosen, setSelected] = useState<Category>(first)
  const total = pending.absences + pending.swaps + pending.vacations + pending.overtime + pending.invitations + pending.joinRequests
  // Si lo elegido se vació (p. ej. tras aprobar), mostrar la primera categoría con pendientes
  const selected = pending[chosen] === 0 && total > 0 ? first : chosen
  const cat = CATEGORIES.find((c) => c.key === selected)!

  return (
    <Panel title="Solicitudes pendientes"
           subtitle={total === 0 ? 'No hay nada esperando tu respuesta.' : `${total} ${total === 1 ? 'solicitud espera' : 'solicitudes esperan'} tu respuesta.`}>
      {total === 0 ? (
        <p className="flex items-center gap-2 text-sm text-slate-600"><Icon name="check" className="h-5 w-5 text-emerald-600" />Estás al día. Cuando alguien pida algo, aparece acá.</p>
      ) : (
        <>
          {/* Solo los tipos que tienen algo; con uno solo no hace falta elegir */}
          <ul className="mb-4 flex flex-wrap gap-2" role="tablist" aria-label="Tipos de solicitud">
            {CATEGORIES.filter((c) => pending[c.key] > 0).map((c) => {
              const active = c.key === selected
              return (
                <li key={c.key}>
                  <button type="button" role="tab" aria-selected={active} onClick={() => setSelected(c.key)}
                          className={`flex items-center gap-2 rounded-full border px-3.5 py-2 text-sm font-medium max-sm:min-h-11 ${active ? 'border-indigo-600 bg-indigo-50 text-indigo-700' : 'border-slate-300 text-slate-700 hover:bg-slate-50'}`}>
                    <Icon name={c.icon} className="h-4.5 w-4.5" />{c.label}
                    <span className="min-w-6 rounded-full bg-indigo-600 px-1.5 text-center text-xs font-semibold tabular-nums text-white">{pending[c.key]}</span>
                  </button>
                </li>
              )
            })}
          </ul>
          <div role="tabpanel" className="min-w-0">
            <div className="mb-3 flex items-center justify-between gap-2">
              <p className="text-sm text-slate-600">{cat.hint}</p>
              <Link to={cat.to} className="shrink-0 text-sm font-medium link">{cat.toLabel}</Link>
            </div>
            <PendingList key={`${selected}-${branchId}`} category={selected} branchId={branchId} branchName={branchName}
                         count={pending[selected]} more={cat.to} onChanged={onChanged} />
          </div>
        </>
      )}
    </Panel>
  )
}

function PendingList({ category, branchId, branchName, count, more, onChanged }: {
  category: Category; branchId: number | null; branchName: string | null; count: number; more: string; onChanged: () => void
}) {
  const [absences, setAbsences] = useState<Absence[] | null>(null)
  const [swaps, setSwaps] = useState<Swap[] | null>(null)
  const [vacations, setVacations] = useState<Vacation[] | null>(null)
  const [overtime, setOvertime] = useState<Overtime[] | null>(null)
  const [invited, setInvited] = useState<Employee[] | null>(null)
  const [joins, setJoins] = useState<JoinRequestItem[] | null>(null)
  const [error, setError] = useState(false)

  const load = useCallback(() => {
    setError(false)
    const fail = () => setError(true)
    if (category === 'absences') absencesApi.search({ status: 'REPORTED', branchId: branchId ?? undefined })
      .then((l) => setAbsences([...l].sort((a, b) => a.startsOn.localeCompare(b.startsOn)))).catch(fail)
    if (category === 'swaps') swapsApi.all(true).then((l) => setSwaps(l.filter((w) => w.canDecide
      && (!branchName || w.requesterShift.branchName === branchName || w.targetShift.branchName === branchName)))).catch(fail)
    if (category === 'vacations') vacationsApi.search({ status: 'PENDING', branchId: branchId ?? undefined })
      .then((l) => setVacations([...l].sort((a, b) => a.startsOn.localeCompare(b.startsOn)))).catch(fail)
    if (category === 'overtime') overtimeApi.search({ status: 'PENDING', branchId: branchId ?? undefined })
      .then((l) => setOvertime(l.filter((o) => o.canReview))).catch(fail)
    if (category === 'invitations') employeesApi.list().then((l) => setInvited(l.filter((e) => e.status === 'INVITED'
      && (!branchId || e.branchId === branchId)))).catch(fail)
    if (category === 'joinRequests') joinAdminApi.pending().then(setJoins).catch(fail)
  }, [category, branchId, branchName])

  useEffect(load, [load])

  const changed = () => { load(); onChanged() }
  const items = { absences, swaps, vacations, overtime, invitations: invited, joinRequests: joins }[category]

  if (error) return <Alert>No se pudieron cargar las solicitudes.</Alert>
  if (!items) return <div className="space-y-2"><Skeleton className="h-16" /><Skeleton className="h-16" /></div>

  return (
    <div className="space-y-3">
      {category === 'absences' && <ul className="space-y-3">{absences!.slice(0, SHOWN).map((a) => <AbsenceItem key={a.id} a={a} manager onChange={changed} />)}</ul>}
      {category === 'swaps' && swaps!.slice(0, SHOWN).map((w) => <SwapCard key={w.id} swap={w} onChange={changed} />)}
      {category === 'vacations' && <ul className="space-y-3">{vacations!.slice(0, SHOWN).map((v) => <VacationItem key={v.id} v={v} manager onChange={changed} />)}</ul>}
      {category === 'overtime' && <OvertimeList items={overtime!.slice(0, SHOWN)} showName empty="Nada pendiente." onChange={changed} />}
      {category === 'invitations' && (
        <ul className="divide-y divide-slate-100 rounded-lg border border-slate-200 text-sm">
          {invited!.slice(0, 6).map((e) => (
            <li key={e.id} className="flex flex-wrap items-center justify-between gap-x-3 gap-y-0.5 px-3 py-2">
              <Link to={`/employees/${e.id}`} className="font-medium link">{fullName(e)}</Link>
              <span className="min-w-0 truncate text-slate-500">{e.branchName ?? e.email}</span>
            </li>
          ))}
        </ul>
      )}
      {category === 'joinRequests' && (
        <ul className="divide-y divide-slate-100 rounded-lg border border-slate-200 text-sm">
          {joins!.slice(0, 6).map((j) => (
            <li key={j.id} className="flex flex-wrap items-center justify-between gap-x-3 gap-y-0.5 px-3 py-2">
              <span className="font-medium text-slate-800">{fullName(j)}</span>
              <span className="text-slate-500">{formatDateTime(j.createdAt)}</span>
            </li>
          ))}
        </ul>
      )}
      {count > (category === 'invitations' || category === 'joinRequests' ? 6 : SHOWN) && (
        <Link to={more} className="block text-center text-sm font-medium link">Ver las {count}</Link>
      )}
    </div>
  )
}
