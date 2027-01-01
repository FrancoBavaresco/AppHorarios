import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { IssueFilter, IssueList } from '../../components/schedule/IssueList'
import { issueCounts, issueKind } from '../../components/schedule/issueKinds'
import { Alert, Card, InfoNote } from '../../components/ui'
import { schedulesApi } from '../../services/schedules'
import type { BranchAlerts, MonthAlerts } from '../../types/schedule'
import { monthLabel, monthName, shiftMonth, todayIso } from '../../utils/dates'

/** Página «Alertas» (encargados y dueño): alertas de planificación del mes, por sucursal, filtrables por causa. */
export default function AlertsPage() {
  const today = todayIso()
  const current = { year: Number(today.slice(0, 4)), month: Number(today.slice(5, 7)) }
  const [ym, setYm] = useState(current)
  const [data, setData] = useState<MonthAlerts | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [type, setType] = useState<string | null>(null)
  const [branch, setBranch] = useState<number | null>(null)

  useEffect(() => {
    let alive = true
    setData(null)
    setError(null)
    schedulesApi.alerts(ym.year, ym.month)
      .then((d) => { if (alive) setData(d) })
      .catch(() => { if (alive) setError('No se pudieron cargar las alertas.') })
    return () => { alive = false }
  }, [ym])

  const isCurrent = ym.year === current.year && ym.month === current.month
  const branches = data?.branches ?? []
  const shown = branch == null ? branches : branches.filter((b) => b.branchId === branch)
  const pool = shown.flatMap((b) => b.issues)
  const total = branches.reduce((n, b) => n + b.issues.length, 0)
  const withAlerts = branches.filter((b) => b.issues.length > 0).length
  const noSchedule = branches.filter((b) => b.scheduleId == null).length

  return (
    <div className="space-y-5">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div>
          <h1 className="text-2xl font-semibold">Alertas</h1>
          <p className="text-sm text-slate-500">Posibles problemas en los calendarios de cada sucursal: quién trabaja solo, falta de francos, descansos cortos y más.</p>
        </div>
        <div className="flex items-center gap-2">
          <button type="button" aria-label="Mes anterior" onClick={() => setYm(shiftMonth(ym.year, ym.month, -1))}
                  className="rounded-md border border-slate-300 px-2.5 py-1 text-slate-600 hover:bg-slate-100 max-sm:min-h-11 max-sm:min-w-11">‹</button>
          <span className="min-w-36 text-center font-semibold">{monthLabel(ym.year, ym.month)}</span>
          <button type="button" aria-label="Mes siguiente" onClick={() => setYm(shiftMonth(ym.year, ym.month, 1))}
                  className="rounded-md border border-slate-300 px-2.5 py-1 text-slate-600 hover:bg-slate-100 max-sm:min-h-11 max-sm:min-w-11">›</button>
          {!isCurrent && <button type="button" onClick={() => setYm(current)} className="text-sm font-medium link">Este mes</button>}
        </div>
      </div>

      {error && <Alert>{error}</Alert>}
      {!data && !error && <p className="text-slate-500">Cargando…</p>}

      {data && branches.length === 0 && <InfoNote>No hay sucursales activas. Creá una en «Sucursales» para planificar horarios.</InfoNote>}

      {data && branches.length > 0 && (
        <>
          <div className="grid gap-3 sm:grid-cols-3">
            <Stat value={total} label={total === 1 ? 'alerta en el mes' : 'alertas en el mes'} tone={total ? 'warn' : 'ok'} />
            <Stat value={`${withAlerts} de ${branches.length}`} label={branches.length === 1 ? 'sucursal con alertas' : 'sucursales con alertas'} tone={withAlerts ? 'warn' : 'ok'} />
            <Stat value={noSchedule} label={noSchedule === 1 ? 'sucursal sin calendario' : 'sucursales sin calendario'} tone={noSchedule ? 'muted' : 'ok'} />
          </div>

          <Card className="space-y-3">
            <div>
              <p className="mb-1.5 text-xs font-semibold uppercase tracking-wide text-slate-500">Tipo de alerta</p>
              <IssueFilter issues={pool} value={type} onChange={setType} />
            </div>
            {branches.length > 1 && (
              <div>
                <p className="mb-1.5 text-xs font-semibold uppercase tracking-wide text-slate-500">Sucursal</p>
                <div className="flex flex-wrap gap-1.5" role="group" aria-label="Filtrar por sucursal">
                  {[{ id: null as number | null, name: 'Todas', n: total }, ...branches.map((b) => ({ id: b.branchId as number | null, name: b.branchName, n: b.issues.length }))].map((o) => (
                    <button key={o.id ?? 'all'} type="button" onClick={() => setBranch(o.id)} aria-pressed={branch === o.id}
                            className={`rounded-full px-2.5 py-1 text-xs font-medium ring-1 max-sm:min-h-10 max-sm:px-3 ${branch === o.id ? 'bg-indigo-600 text-white ring-indigo-600' : 'text-slate-600 ring-slate-300 hover:bg-slate-50'}`}>
                      {o.name} ({o.n})
                    </button>
                  ))}
                </div>
              </div>
            )}
          </Card>

          <div className="space-y-4">
            {shown.map((b) => <BranchSection key={b.branchId} b={b} type={type} month={monthName(ym.month)} />)}
          </div>
        </>
      )}
    </div>
  )
}

function Stat({ value, label, tone }: { value: number | string; label: string; tone: 'ok' | 'warn' | 'muted' }) {
  const color = tone === 'warn' ? 'text-amber-700' : tone === 'ok' ? 'text-green-700' : 'text-slate-700'
  return (
    <Card className="!px-5 !py-3">
      <p className={`text-2xl font-bold tabular-nums ${color}`}>{value}</p>
      <p className="text-sm text-slate-500">{label}</p>
    </Card>
  )
}

function StatusBadge({ b }: { b: BranchAlerts }) {
  if (b.scheduleId == null) return <span className="rounded-full bg-slate-100 px-2 py-0.5 text-xs font-medium text-slate-600 ring-1 ring-slate-300">Sin calendario</span>
  if (b.status === 'PUBLISHED') return <span className="rounded-full bg-green-50 px-2 py-0.5 text-xs font-medium text-green-700 ring-1 ring-green-200">Publicado · v{b.version}</span>
  return <span className="rounded-full bg-amber-50 px-2 py-0.5 text-xs font-medium text-amber-800 ring-1 ring-amber-200">Borrador</span>
}

function BranchSection({ b, type, month }: { b: BranchAlerts; type: string | null; month: string }) {
  const list = type ? b.issues.filter((i) => i.code === type) : b.issues
  return (
    <Card className="overflow-hidden !p-0">
      <div className="flex flex-wrap items-center gap-x-3 gap-y-2 border-b border-slate-200 px-4 py-3">
        <h2 className="text-lg font-semibold">{b.branchName}</h2>
        <StatusBadge b={b} />
        {b.issues.length > 0 && (
          <div className="flex flex-wrap items-center gap-2" aria-label="Alertas por tipo">
            {issueCounts(b.issues).map(([code, n]) => (
              <span key={code} title={issueKind(code).label} className="inline-flex items-center gap-1 text-xs font-medium text-slate-600">
                <span aria-hidden className={`h-2.5 w-2.5 rounded-full ${issueKind(code).dot}`} />{n}
                <span className="sr-only">{issueKind(code).label}</span>
              </span>
            ))}
          </div>
        )}
        <span className="ml-auto">
          {b.scheduleId != null ? (
            <Link to={`/schedules/${b.scheduleId}`} className="text-sm font-medium link">Abrir calendario →</Link>
          ) : (
            <Link to={`/branches/${b.branchId}`} className="text-sm font-medium link">Ir a la sucursal →</Link>
          )}
        </span>
      </div>
      <div className="px-4 py-3">
        {b.scheduleId == null ? (
          <p className="text-sm text-slate-500">No hay calendario de {month} para esta sucursal, así que no hay nada que revisar.</p>
        ) : b.issues.length === 0 ? (
          <p className="flex items-center gap-2 text-sm font-medium text-green-700">
            <svg aria-hidden viewBox="0 0 24 24" className="h-4 w-4 fill-current"><path d="M9 16.2 4.8 12l-1.4 1.4L9 19 21 7l-1.4-1.4L9 16.2Z" /></svg>
            Sin alertas: el calendario está en orden.
          </p>
        ) : list.length === 0 ? (
          <p className="text-sm text-slate-500">Sin alertas de este tipo en esta sucursal.</p>
        ) : (
          <IssueList key={type ?? 'all'} issues={list} showDate limit={6} />
        )}
      </div>
    </Card>
  )
}
