import { useEffect, useState } from 'react'
import { Link, useNavigate, useSearchParams } from 'react-router-dom'
import MonthNav, { currentMonth, type YearMonth } from '../../components/MonthNav'
import { Alert, Button, Card, InfoNote } from '../../components/ui'
import { ApiError } from '../../services/api'
import { branchesApi } from '../../services/branches'
import { schedulesApi } from '../../services/schedules'
import type { Branch } from '../../types/branch'
import type { ScheduleSummary } from '../../types/schedule'
import { monthLabel, monthName, pad, shiftMonth } from '../../utils/dates'
import { formatDateTime } from '../../utils/format'
import { StatusPill } from '../branches/BranchSchedules'

const parseMonth = (v: string | null): YearMonth => {
  const m = /^(\d{4})-(0[1-9]|1[0-2])$/.exec(v ?? '')
  return m ? { year: Number(m[1]), month: Number(m[2]) } : currentMonth()
}

/** «Horarios»: el calendario del mes de cada sucursal, para abrirlo o crearlo desde un solo lugar. */
export default function SchedulesPage() {
  const navigate = useNavigate()
  const [params, setParams] = useSearchParams()
  const ym = parseMonth(params.get('month'))
  const prev = shiftMonth(ym.year, ym.month, -1)
  const [branches, setBranches] = useState<Branch[] | null>(null)
  const [schedules, setSchedules] = useState<ScheduleSummary[]>([])
  const [copyPrevious, setCopyPrevious] = useState(true)
  const [creating, setCreating] = useState<number | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    Promise.all([branchesApi.list(), schedulesApi.list()])
      .then(([b, s]) => { setSchedules(s); setBranches(b) })
      .catch(() => setError('No se pudieron cargar los horarios.'))
  }, [])

  const find = (branchId: number, m: YearMonth) => schedules.find((s) => s.branchId === branchId && s.year === m.year && s.month === m.month)
  // Una sucursal inactiva solo aparece en los meses en que tiene calendario
  const rows = (branches ?? []).map((b) => ({ b, s: find(b.id, ym), previous: find(b.id, prev) })).filter((r) => r.b.active || r.s)
  const canCopy = rows.some((r) => !r.s && r.previous)

  async function create(branchId: number, copy: boolean) {
    setCreating(branchId)
    setError(null)
    try {
      const r = await schedulesApi.create(branchId, ym.year, ym.month, copy)
      navigate(`/schedules/${r.schedule.id}${r.copied ? `?copied=${r.copied.created}` : ''}`)
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'No se pudo conectar con el servidor.')
      setCreating(null)
    }
  }

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-2xl font-bold">Horarios</h1>
          <p className="text-sm text-slate-500">Elegí el mes y abrí el calendario de cada sucursal para cargar turnos y publicarlo.</p>
        </div>
        <MonthNav value={ym} onChange={(m) => setParams({ month: `${m.year}-${pad(m.month)}` }, { replace: true })} />
      </div>
      {error && <Alert>{error}</Alert>}

      {!branches ? (!error && <p className="text-slate-500">Cargando…</p>) : rows.length === 0 ? (
        <InfoNote>No hay sucursales activas. Creá o reactivá una en «Sucursales».</InfoNote>
      ) : (
        <>
          {canCopy && (
            <label className="flex items-center gap-2 text-sm">
              <input type="checkbox" checked={copyPrevious} onChange={(e) => setCopyPrevious(e.target.checked)} />
              Al crear, copiar los turnos de {monthName(prev.month)}
            </label>
          )}
          <Card className="!p-0">
            <ul className="divide-y divide-slate-100">
              {rows.map(({ b, s, previous }) => (
                <li key={b.id} className="flex flex-wrap items-center gap-x-4 gap-y-2 px-4 py-3">
                  <div className="min-w-40 flex-1">
                    <p className="font-semibold">{b.name}</p>
                    <p className="text-xs text-slate-500">
                      {b.active ? `${b.employees} ${b.employees === 1 ? 'empleado' : 'empleados'}` : 'Inactiva'}
                      {s?.publishedAt && ` · Publicado ${formatDateTime(s.publishedAt)}`}
                    </p>
                  </div>
                  <div className="flex items-center gap-4 max-sm:w-full max-sm:justify-between">
                  {s ? <StatusPill s={s} />
                    : <span className="rounded-full bg-slate-100 px-2 py-0.5 text-xs font-medium text-slate-600 ring-1 ring-slate-200">Sin crear</span>}
                  {s ? (
                    <Link to={`/schedules/${s.id}`} aria-label={`Abrir ${monthLabel(s.year, s.month)} de ${b.name}`}
                          className="rounded-lg border border-slate-300 bg-surface px-4 py-2 text-sm font-medium hover:bg-slate-50">Abrir</Link>
                  ) : (
                    <Button disabled={creating != null} aria-label={`Crear ${monthLabel(ym.year, ym.month)} de ${b.name}`}
                            onClick={() => create(b.id, copyPrevious && !!previous)}>{creating === b.id ? 'Creando…' : 'Crear'}</Button>
                  )}
                  </div>
                </li>
              ))}
            </ul>
          </Card>
          <p className="text-sm text-slate-600">
            Los empleados ven los turnos recién cuando publicás el calendario. Los turnos tipo (Mañana, Tarde, Franco…) se editan en{' '}
            <Link to="/templates" className="font-medium text-indigo-600 hover:underline">Plantillas</Link>.
          </p>
        </>
      )}
    </div>
  )
}
