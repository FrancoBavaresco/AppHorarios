import { useState } from 'react'
import { Link } from 'react-router-dom'
import type { BranchPlan, DashboardKpis, DashboardPerson, MonthStatus } from '../../types/dashboard'
import { monthName, pad } from '../../utils/dates'
import { Panel, ProgressBar, StatusPill } from './Panel'

const pct = (n: number, of: number) => (of ? Math.round((n / of) * 100) : 0)

function MonthChip({ m }: { m: MonthStatus }) {
  const name = monthName(m.month).slice(0, 3)
  if (m.status === 'PUBLISHED') return <StatusPill tone="good">{name}: publicado</StatusPill>
  if (m.status === 'DRAFT') return <StatusPill tone="warn">{name}: borrador</StatusPill>
  return <StatusPill tone="neutral">{name}: sin calendario</StatusPill>
}

function BranchRow({ p }: { p: BranchPlan }) {
  const target = p.months.find((m) => m.status !== 'PUBLISHED') ?? p.months[0]
  return (
    <li className="rounded-lg border border-slate-200 p-4">
      <div className="flex flex-wrap items-center justify-between gap-x-3 gap-y-1">
        <Link to={`/branches/${p.branchId}`} className="font-medium text-slate-900 hover:link max-sm:inline-flex max-sm:min-h-11 max-sm:items-center">{p.name}</Link>
        <span className="text-sm tabular-nums text-slate-600">
          {p.staff ? `${p.withPublished} de ${p.staff} con horario` : 'Sin personal'}
        </span>
      </div>
      {p.staff > 0 && (
        <div className="mt-1.5">
          <ProgressBar label={`${p.withPublished} de ${p.staff} con horario publicado`}
                       parts={[{ pct: pct(p.withPublished, p.staff), cls: 'bg-indigo-600' }, { pct: pct(p.withDraftOnly, p.staff), cls: 'bg-indigo-300' }]} />
        </div>
      )}
      <div className="mt-2 flex flex-wrap items-center gap-1.5">
        {p.months.map((m) => <MonthChip key={`${m.year}-${m.month}`} m={m} />)}
        {target && (
          <Link to={target.scheduleId ? `/schedules/${target.scheduleId}` : `/schedules?month=${target.year}-${pad(target.month)}`}
                className="ml-auto text-sm font-medium link">
            {target.scheduleId ? (target.status === 'PUBLISHED' ? 'Modificar' : 'Completar y publicar') : 'Crear calendario'}
          </Link>
        )}
      </div>
    </li>
  )
}

/** Estado de planificación: cuánta gente tiene horario publicado en el período, en total y por sucursal. */
export default function PlanningStatus({ k, planning, unscheduled }: { k: DashboardKpis; planning: BranchPlan[]; unscheduled: DashboardPerson[] }) {
  const [showMissing, setShowMissing] = useState(false)

  return (
    <Panel title="Horarios por sucursal" subtitle="Cada persona ve sus turnos recién cuando publicás" link="/schedules" linkLabel="Ir a horarios">
      {planning.length > 0 && <ul className="mb-4 grid gap-3 md:grid-cols-2">{planning.map((p) => <BranchRow key={p.branchId} p={p} />)}</ul>}
      {k.staffToPlan === 0 ? (
        k.activeEmployees + k.invited > 0
          ? <p className="text-sm text-slate-500">Nadie con horario fijo para planificar en este período. Quien rota (franqueros, refuerzos, a prueba) se cuenta cuando tiene turnos.</p>
          : <p className="text-sm text-slate-500">No hay empleados para planificar. <Link to="/employees/new" className="font-medium link">Invitá a tu equipo</Link>.</p>
      ) : (
        <>
          {unscheduled.length > 0 && (
            <div>
              <button type="button" onClick={() => setShowMissing((v) => !v)} aria-expanded={showMissing}
                      className="text-sm font-medium link">
                {showMissing ? 'Ocultar' : 'Ver'} quiénes no tienen horario publicado ({unscheduled.length})
              </button>
              {showMissing && (
                <ul className="mt-2 max-h-52 divide-y divide-slate-100 overflow-y-auto rounded-lg border border-slate-200 text-sm">
                  {unscheduled.map((u) => (
                    <li key={u.membershipId} className="flex items-center justify-between gap-3 px-3 py-1.5">
                      <Link to={`/employees/${u.membershipId}`} className="truncate font-medium text-slate-800 hover:link">{u.name}</Link>
                      <span className="shrink-0 text-xs text-slate-500">{u.branchName ?? 'Sin sucursal'}{u.draftOnly && ' · en borrador'}</span>
                    </li>
                  ))}
                </ul>
              )}
            </div>
          )}
        </>
      )}
    </Panel>
  )
}
