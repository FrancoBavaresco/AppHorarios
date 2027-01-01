import { useEffect, useState } from 'react'
import { useSearchParams } from 'react-router-dom'
import MonthNav, { currentMonth, type YearMonth } from '../../components/MonthNav'
import { ComparisonChart, TrendChart, TypeBars } from '../../components/stats/charts'
import IndividualStatsView from '../../components/stats/IndividualStatsView'
import StatTiles, { StatCounts } from '../../components/stats/StatTiles'
import { differenceTone, notRecorded } from '../../utils/stats'
import { Alert, Card, Tabs } from '../../components/ui'
import { useAuth } from '../../hooks/useAuth'
import { ApiError } from '../../services/api'
import { branchesApi } from '../../services/branches'
import { statisticsApi } from '../../services/hours'
import type { CompanyStats, IndividualStats } from '../../types/hours'
import { manages } from '../../types/auth'
import DownloadButton from '../../components/DownloadButton'

const selectCls = 'rounded-lg border border-slate-300 bg-surface px-3 py-2 text-sm'
const TOP = 10
const plain = (s: string) => s.normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase()
/** Horas de diferencia para ordenar; sin nada registrado todavía no hay diferencia que mostrar. */
const gap = (e: CompanyStats['employees'][number]) => (notRecorded(e.summary) ? 0 : Math.abs(e.summary.differenceHours))

/** RF-08: estadísticas personales y, para encargados, de la empresa e individuales de cada empleado. */
export default function StatisticsPage() {
  const { me } = useAuth()
  const isManager = manages(me?.role)
  const [params, setParams] = useSearchParams()
  const [month, setMonth] = useState<YearMonth>(currentMonth())
  const person = params.get('employee') ? Number(params.get('employee')) : null
  const view = !isManager ? 'me' : person ? 'employee' : 'company'

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h1 className="text-2xl font-bold">Estadísticas</h1>
        <MonthNav value={month} onChange={setMonth} />
      </div>
      <details className="text-sm text-slate-600">
        <summary className="w-fit cursor-pointer font-medium link">¿Qué significa cada número?</summary>
        <ul className="mt-2 list-disc space-y-1 pl-5">
          <li>Programadas: los turnos de calendarios publicados.</li>
          <li>Registradas: fichajes, importaciones y lo que carga el encargado.</li>
          <li>Extras: solo las aprobadas.</li>
        </ul>
      </details>
      {view === 'me' && <Personal month={month} />}
      {view === 'company' && <Company month={month} onPick={(id) => setParams({ employee: String(id) })} />}
      {view === 'employee' && person && <Employee id={person} month={month} onBack={() => setParams({})} />}
    </div>
  )
}

function useLoad<T>(fn: () => Promise<T>, deps: unknown[]) {
  const [data, setData] = useState<T | null>(null)
  const [error, setError] = useState<string | null>(null)
  useEffect(() => {
    setError(null)
    fn().then(setData).catch((e) => setError(e instanceof ApiError ? e.message : 'No se pudieron cargar las estadísticas.'))
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, deps)
  return { data, error }
}

function Personal({ month }: { month: YearMonth }) {
  const { data, error } = useLoad<IndividualStats>(() => statisticsApi.me(month.year, month.month), [month])
  if (error) return <Alert>{error}</Alert>
  return data ? (
    <div className="space-y-3">
      <div className="flex justify-end">
        <DownloadButton label="Mi informe (PDF)" download={() => statisticsApi.exportMePdf(month.year, month.month)} />
      </div>
      <IndividualStatsView stats={data} />
    </div>
  ) : <p className="text-slate-500">Cargando…</p>
}

function Employee({ id, month, onBack }: { id: number; month: YearMonth; onBack: () => void }) {
  const { data, error } = useLoad<IndividualStats>(() => statisticsApi.employee(id, month.year, month.month), [id, month])
  return (
    <div className="space-y-3">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <button onClick={onBack} className="text-sm font-medium link">← Toda la empresa</button>
        <DownloadButton label="Informe individual (PDF)" download={() => statisticsApi.exportEmployeePdf(id, month.year, month.month)} />
      </div>
      {error && <Alert>{error}</Alert>}
      {data && (
        <>
          <h2 className="text-lg font-semibold">{data.name}
            <span className="ml-2 text-sm font-normal text-slate-500">{data.branchName}{data.floater && ' · franquero'}</span></h2>
          <IndividualStatsView stats={data} />
        </>
      )}
      {!data && !error && <p className="text-slate-500">Cargando…</p>}
    </div>
  )
}

function Company({ month, onPick }: { month: YearMonth; onPick: (id: number) => void }) {
  const [branchId, setBranchId] = useState<number | ''>('')
  const [branches, setBranches] = useState<{ id: number; name: string }[]>([])
  const [exporting, setExporting] = useState(false)
  useEffect(() => { branchesApi.list().then((l) => setBranches(l.map((b) => ({ id: b.id, name: b.name })))).catch(() => {}) }, [])
  const { data, error } = useLoad<CompanyStats>(() => statisticsApi.company(month.year, month.month, branchId || undefined), [month, branchId])

  async function exportExcel() {
    setExporting(true)
    try { await statisticsApi.exportCompany(month.year, month.month, branchId || undefined) } finally { setExporting(false) }
  }

  const [tab, setTab] = useState<'summary' | 'people' | 'shifts' | 'trend'>('summary')
  const [search, setSearch] = useState('')
  const matches = (name: string) => plain(name).includes(plain(search.trim()))
  const listed = (data?.employees ?? []).filter((e) => matches(e.name))
  const active = listed.filter((e) => e.summary.shifts > 0 || e.summary.workedHours > 0 || e.summary.overtimeHours > 0)
  // Con muchas personas las barras no se pueden leer: quedan las de mayor diferencia; las demás, en la tabla
  const compared = active.length <= TOP ? active : [...active].sort((a, b) => gap(b) - gap(a) || b.summary.scheduledHours - a.summary.scheduledHours).slice(0, TOP)
  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center gap-2">
        {branches.length > 1 && (
          <select aria-label="Sucursal" value={branchId} onChange={(e) => setBranchId(e.target.value ? Number(e.target.value) : '')} className={selectCls}>
            <option value="">Todas las sucursales</option>
            {branches.map((b) => <option key={b.id} value={b.id}>{b.name}</option>)}
          </select>
        )}
        {(data?.employees.length ?? 0) > TOP && (
          <input type="search" aria-label="Buscar empleado" placeholder="Buscar empleado…" value={search} onChange={(e) => setSearch(e.target.value)}
                 className={`${selectCls} max-sm:w-full`} />
        )}
        <button onClick={exportExcel} disabled={exporting}
                className="ml-auto rounded-lg border border-slate-300 bg-surface px-3 py-2 text-sm font-medium hover:bg-slate-50 max-sm:min-h-11 disabled:opacity-50">
          {exporting ? 'Exportando…' : 'Informe mensual (Excel)'}
        </button>
        <DownloadButton label="Informe mensual (PDF)" download={() => statisticsApi.exportCompanyPdf(month.year, month.month, branchId || undefined)} />
      </div>
      {error && <Alert>{error}</Alert>}
      {!data ? !error && <p className="text-slate-500">Cargando…</p> : (
        <>
          <Tabs label="Estadísticas" value={tab} onChange={setTab}
                tabs={[['summary', 'Resumen'], ['people', 'Por empleado'], ['shifts', 'Turnos y sucursales'], ['trend', 'Últimos 6 meses']]} />
          {tab === 'summary' && <>
          <StatTiles s={data.totals} pendingOvertime={data.pendingOvertime ? `Aprobadas · ${data.pendingOvertime} pedido(s) por aprobar` : 'Aprobadas'} />
            <Card>
              <h2 className="mb-2 font-semibold">Comparación entre empleados</h2>
              {active.length > TOP && (
                <p className="mb-2 text-sm text-slate-600">
                  {compared.some((e) => gap(e) > 0) ? `Los ${TOP} con mayor diferencia entre lo programado y lo registrado.` : `Los ${TOP} con más horas programadas.`}
                  {' '}Los {active.length} están en «Por empleado».
                </p>
              )}
              {active.length === 0 ? <p className="text-sm text-slate-500">{search ? 'Nadie con ese nombre tiene horas en el período.' : `Sin horas en ${data.periodLabel}.`}</p> : (
                <ComparisonChart rows={compared.map((e) => ({ name: e.name, ...e.summary }))} />
              )}
            </Card>
          </>}
          {tab === 'shifts' && <>
            <StatCounts s={data.totals} />
            <div className="grid items-start gap-4 lg:grid-cols-2">
              <Card>
                <h2 className="mb-3 font-semibold">Distribución de turnos</h2>
                <TypeBars items={data.types} />
              </Card>
              {data.branches.length > 1 && (
                <Card>
                  <h2 className="mb-2 font-semibold">Por sucursal</h2>
                  <table className="w-full text-sm">
                    <thead className="text-left text-xs uppercase text-slate-500"><tr><th className="py-1">Sucursal</th><th className="py-1 text-right">Prog.</th><th className="py-1 text-right">Reg.</th><th className="py-1 text-right">Extra</th></tr></thead>
                    <tbody>{data.branches.map((b) => (
                      <tr key={b.branchId} className="border-t border-slate-100"><td className="py-1">{b.name}</td>
                        <td className="py-1 text-right tabular-nums">{b.scheduledHours}</td><td className="py-1 text-right tabular-nums">{b.workedHours}</td>
                        <td className="py-1 text-right tabular-nums">{b.overtimeHours}</td></tr>
                    ))}</tbody>
                  </table>
                </Card>
              )}
            </div>
          </>}

          {tab === 'people' && <Card className="p-0">
            <h2 className="px-4 pt-4 font-semibold">Empleados — {data.periodLabel}{data.branchName && ` · ${data.branchName}`}</h2>
            <div className="overflow-x-auto">
              <table className="w-full text-sm">
                <thead className="text-left text-xs uppercase text-slate-500">
                  <tr>
                    <th className="px-4 py-2">Empleado</th><th className="px-2 py-2 text-right">Prog.</th><th className="px-2 py-2 text-right">Esperadas</th>
                    <th className="px-2 py-2 text-right">Reg.</th><th className="px-2 py-2 text-right">Dif.</th><th className="px-2 py-2 text-right">Extras</th>
                    <th className="px-2 py-2 text-right">Turnos</th><th className="px-2 py-2 text-right">Días trab.</th><th className="px-4 py-2 text-right">Francos</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100">
                  {listed.map((e) => (
                    <tr key={e.membershipId} className="hover:bg-slate-50">
                      <td className="px-4 py-2">
                        <button onClick={() => onPick(e.membershipId)} className="font-medium link">{e.name}</button>
                        <span className="block text-xs text-slate-500">{e.branchName}{e.floater && ' · franquero'}{!e.active && ' · baja'}</span>
                      </td>
                      <td className="px-2 py-2 text-right tabular-nums">{e.summary.scheduledHours}</td>
                      <td className="px-2 py-2 text-right tabular-nums text-slate-500">{e.expectedHours ?? '—'}</td>
                      <td className="px-2 py-2 text-right tabular-nums">{e.summary.workedHours}{e.summary.unrecordedShifts > 0 && <span className="ml-1 text-xs text-amber-700" title="Turnos ya ocurridos sin registrar">({e.summary.unrecordedShifts} sin reg.)</span>}{e.summary.absentShifts > 0 && <span className="ml-1 text-xs text-absence-text" title="Turnos en días de falta o licencia">({e.summary.absentShifts} aus.)</span>}</td>
                      <td className={`px-2 py-2 text-right tabular-nums ${differenceTone(e.summary)}`}>
                        {notRecorded(e.summary) ? '—' : `${e.summary.differenceHours > 0 ? '+' : ''}${e.summary.differenceHours}`}</td>
                      <td className="px-2 py-2 text-right tabular-nums">{e.summary.overtimeHours}</td>
                      <td className="px-2 py-2 text-right tabular-nums">{e.summary.shifts}</td>
                      <td className="px-2 py-2 text-right tabular-nums">{e.summary.workedDays}</td>
                      <td className="px-4 py-2 text-right tabular-nums">{e.summary.daysOff}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </Card>}

          {tab === 'trend' && <Card>
            <h2 className="mb-2 font-semibold">Totales por mes</h2>
            <TrendChart data={data.trend} />
          </Card>}
        </>
      )}
    </div>
  )
}
