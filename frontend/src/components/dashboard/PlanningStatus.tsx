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
    <li className="py-3 first:pt-0 last:pb-0">
      <div className="flex flex-wrap items-center justify-between gap-x-3 gap-y-1">
        <Link to={`/branches/${p.branchId}`} className="font-medium text-slate-900 hover:text-indigo-700 hover:underline">{p.name}</Link>
        <span className="text-sm tabular-nums text-slate-600">
          {p.staff ? <>{p.withPublished}/{p.staff} <span className="text-slate-400">·</span> {pct(p.withPublished, p.staff)}%</> : 'Sin personal'}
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
                className="ml-auto text-sm font-medium text-indigo-600 hover:underline">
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
  const done = pct(k.staffWithPublished, k.staffToPlan)
  const without = k.staffToPlan - k.staffWithPublished - k.staffWithDraftOnly

  return (
    <Panel title="Estado de planificación" subtitle="Personal con turnos publicados en el período" link="/schedules" linkLabel="Ir a horarios">
      {k.staffToPlan === 0 ? (
        k.activeEmployees + k.invited > 0
          ? <p className="text-sm text-slate-500">Nadie con horario fijo para planificar en este período. Quien rota (franqueros, refuerzos, a prueba) se cuenta cuando tiene turnos.</p>
          : <p className="text-sm text-slate-500">No hay empleados para planificar. <Link to="/employees/new" className="font-medium text-indigo-600 hover:underline">Invitá a tu equipo</Link>.</p>
      ) : (
        <>
          <div className="flex items-baseline justify-between gap-2">
            <p className="text-3xl font-bold tabular-nums text-slate-900">{done}%</p>
            <p className="text-sm text-slate-500">{k.staffWithPublished} de {k.staffToPlan} personas</p>
          </div>
          <div className="mt-2">
            <ProgressBar label={`${done}% del personal con horario publicado`}
                         parts={[{ pct: done, cls: 'bg-indigo-600' }, { pct: pct(k.staffWithDraftOnly, k.staffToPlan), cls: 'bg-indigo-300' }]} />
          </div>
          <dl className="mt-3 grid grid-cols-3 gap-2 text-center text-sm">
            {([['Con horario', k.staffWithPublished, 'bg-indigo-600'], ['En borrador', k.staffWithDraftOnly, 'bg-indigo-300'], ['Sin horario', without, 'bg-slate-300']] as const).map(([label, n, dot]) => (
              <div key={label} className="rounded-lg bg-slate-50 px-2 py-2">
                <dt className="flex items-center justify-center gap-1.5 text-xs text-slate-500"><span aria-hidden className={`h-2 w-2 rounded-full ${dot}`} />{label}</dt>
                <dd className="mt-0.5 text-lg font-semibold tabular-nums text-slate-900">{n}</dd>
              </div>
            ))}
          </dl>
          {unscheduled.length > 0 && (
            <div className="mt-3">
              <button type="button" onClick={() => setShowMissing((v) => !v)} aria-expanded={showMissing}
                      className="text-sm font-medium text-indigo-600 hover:underline">
                {showMissing ? 'Ocultar' : 'Ver'} quiénes no tienen horario publicado ({unscheduled.length})
              </button>
              {showMissing && (
                <ul className="mt-2 max-h-52 divide-y divide-slate-100 overflow-y-auto rounded-lg border border-slate-200 text-sm">
                  {unscheduled.map((u) => (
                    <li key={u.membershipId} className="flex items-center justify-between gap-3 px-3 py-1.5">
                      <Link to={`/employees/${u.membershipId}`} className="truncate font-medium text-slate-800 hover:text-indigo-700 hover:underline">{u.name}</Link>
                      <span className="shrink-0 text-xs text-slate-500">{u.branchName ?? 'Sin sucursal'}{u.draftOnly && ' · en borrador'}</span>
                    </li>
                  ))}
                </ul>
              )}
            </div>
          )}
        </>
      )}
      {planning.length > 0 && (
        <div className="mt-4 border-t border-slate-200 pt-4">
          <h3 className="mb-3 text-xs font-semibold uppercase tracking-wide text-slate-500">Por sucursal</h3>
          <ul className="divide-y divide-slate-100">{planning.map((p) => <BranchRow key={p.branchId} p={p} />)}</ul>
        </div>
      )}
    </Panel>
  )
}
