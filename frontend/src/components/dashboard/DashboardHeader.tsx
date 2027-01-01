import type { DashboardPeriod } from '../../types/dashboard'
import { monthName } from '../../utils/dates'

const PERIODS: [DashboardPeriod, string][] = [['WEEK', 'Semana actual'], ['MONTH', 'Mes actual']]

/** «Semana del 21 al 27 de diciembre» o «Diciembre 2026». */
export function rangeLabel(period: DashboardPeriod, from: string, to: string) {
  const [fy, fm, fd] = from.split('-').map(Number)
  const [, tm, td] = to.split('-').map(Number)
  if (period === 'MONTH') return `${monthName(fm)[0].toUpperCase()}${monthName(fm).slice(1)} ${fy}`
  return fm === tm
    ? `Semana del ${fd} al ${td} de ${monthName(fm)}`
    : `Semana del ${fd} de ${monthName(fm)} al ${td} de ${monthName(tm)}`
}

/** Bienvenida y contexto: saludo, empresa, período y sucursal (los filtros mueven todo el inicio). */
export default function DashboardHeader({ firstName, companyName, roleName, period, onPeriod, branchId, onBranch, branches, range }: {
  firstName: string
  companyName: string
  roleName: string
  period: DashboardPeriod
  onPeriod: (p: DashboardPeriod) => void
  branchId: number | null
  onBranch: (id: number | null) => void
  branches: { id: number; name: string }[]
  range: string | null
}) {
  return (
    <div className="flex flex-col gap-4 md:flex-row md:items-end md:justify-between">
      <div className="min-w-0">
        <h1 className="text-2xl font-bold text-slate-900">Hola, {firstName}</h1>
        <p className="mt-0.5 text-slate-600">
          <span className="font-medium text-slate-800">{companyName}</span> · {roleName}
          {range && <span className="text-slate-500"> · {range}</span>}
        </p>
      </div>
      <div className="flex flex-wrap items-center gap-2">
        <div role="group" aria-label="Período" className="inline-flex rounded-lg border border-slate-300 bg-surface p-0.5">
          {PERIODS.map(([p, label]) => (
            <button key={p} type="button" aria-pressed={period === p} onClick={() => onPeriod(p)}
                    className={`rounded-md px-3 py-1.5 text-sm font-medium max-sm:min-h-11 ${period === p ? 'bg-indigo-600 text-white' : 'text-slate-700 hover:bg-slate-100'}`}>
              {label}
            </button>
          ))}
        </div>
        {branches.length > 1 && (
          <select aria-label="Sucursal" value={branchId ?? ''} onChange={(e) => onBranch(e.target.value ? Number(e.target.value) : null)}
                  className="rounded-lg border border-slate-300 bg-surface px-3 py-2 text-sm font-medium text-slate-800 outline-none focus:border-indigo-500 focus:ring-2 focus:ring-indigo-200">
            <option value="">Todas las sucursales</option>
            {branches.map((b) => <option key={b.id} value={b.id}>{b.name}</option>)}
          </select>
        )}
      </div>
    </div>
  )
}
