import { useEffect, useState, type FormEvent } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { Alert, Button, Card, SelectField } from '../../components/ui'
import type { Branch } from '../../types/branch'
import { ApiError } from '../../services/api'
import { schedulesApi } from '../../services/schedules'
import type { ScheduleSummary } from '../../types/schedule'
import { monthLabel, monthName } from '../../utils/dates'
import { formatDateTime } from '../../utils/format'
import DownloadButton from '../../components/DownloadButton'

export function StatusPill({ s }: { s: ScheduleSummary }) {
  return s.status === 'PUBLISHED'
    ? <span className="rounded-full bg-green-50 px-2 py-0.5 text-xs font-medium text-green-700 ring-1 ring-green-200">Publicado · v{s.currentVersion}</span>
    : <span className="rounded-full bg-amber-50 px-2 py-0.5 text-xs font-medium text-amber-800 ring-1 ring-amber-200">Borrador</span>
}

/** Calendarios mensuales de una sucursal: alta (con duplicado del mes anterior) y listado. */
export default function BranchSchedules({ branch }: { branch: Branch }) {
  const navigate = useNavigate()
  const [list, setList] = useState<ScheduleSummary[] | null>(null)
  const [error, setError] = useState<string | null>(null)
  const now = new Date()
  const next = new Date(now.getFullYear(), now.getMonth() + 1, 1)
  const [year, setYear] = useState(next.getFullYear())
  const [month, setMonth] = useState(next.getMonth() + 1)
  const [copyPrevious, setCopyPrevious] = useState(true)
  const [busy, setBusy] = useState(false)
  const [exporting, setExporting] = useState<number | null>(null)

  useEffect(() => {
    schedulesApi.list(branch.id).then(setList).catch(() => setError('No se pudieron cargar los calendarios.'))
  }, [branch.id])

  const exists = list?.some((s) => s.year === year && s.month === month)
  const previousExists = list?.some((s) => (month === 1 ? s.year === year - 1 && s.month === 12 : s.year === year && s.month === month - 1))

  async function create(e: FormEvent) {
    e.preventDefault()
    setBusy(true)
    setError(null)
    try {
      const r = await schedulesApi.create(branch.id, year, month, copyPrevious && !!previousExists)
      const copied = r.copied ? `?copied=${r.copied.created}` : ''
      navigate(`/schedules/${r.schedule.id}${copied}`)
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'No se pudo conectar con el servidor.')
      setBusy(false)
    }
  }

  return (
    <div className="space-y-6">
      {error && <Alert>{error}</Alert>}

      {branch.active && <Card>
        <h2 className="mb-3 font-semibold">Nuevo calendario mensual</h2>
        <form onSubmit={create} className="flex flex-wrap items-end gap-3">
          <div className="w-40">
            <SelectField label="Mes" name="month" value={month} onChange={(e) => setMonth(Number(e.target.value))}>
              {Array.from({ length: 12 }, (_, i) => <option key={i + 1} value={i + 1}>{monthName(i + 1)}</option>)}
            </SelectField>
          </div>
          <div className="w-28">
            <SelectField label="Año" name="year" value={year} onChange={(e) => setYear(Number(e.target.value))}>
              {[now.getFullYear() - 1, now.getFullYear(), now.getFullYear() + 1].map((y) => <option key={y} value={y}>{y}</option>)}
            </SelectField>
          </div>
          <label className={`flex items-center gap-2 pb-2 text-sm ${previousExists ? '' : 'text-slate-400'}`}>
            <input type="checkbox" checked={copyPrevious && !!previousExists} disabled={!previousExists}
                   onChange={(e) => setCopyPrevious(e.target.checked)} />
            Duplicar el mes anterior
          </label>
          <Button type="submit" disabled={busy || !!exists}>{exists ? 'Ya existe' : busy ? 'Creando…' : 'Crear'}</Button>
        </form>
        <p className="mt-2 text-sm text-slate-600">Al duplicar, cada día toma los turnos del mismo día de la semana del mes anterior. Para traer horarios de otra sucursal usá «Copiar horarios» dentro del calendario.</p>
      </Card>}

      <Card className="p-0">
        {!list ? <p className="p-6 text-slate-500">Cargando…</p> : list.length === 0 ? (
          <p className="p-6 text-sm text-slate-500">Todavía no hay calendarios en esta sucursal.</p>
        ) : (
          <ul className="divide-y divide-slate-100">
            {list.map((s) => (
              <li key={s.id} className="flex items-center hover:bg-slate-50">
                <Link to={`/schedules/${s.id}`} className="flex flex-1 flex-wrap items-center justify-between gap-2 px-4 py-3">
                  <span className="font-medium">{monthLabel(s.year, s.month)}</span>
                  <span className="flex items-center gap-3 text-xs text-slate-500">
                    {s.publishedAt && <span className="hidden sm:inline">Publicado {formatDateTime(s.publishedAt)}</span>}
                    <StatusPill s={s} />
                  </span>
                </Link>
                <button disabled={exporting === s.id} aria-label={`Exportar ${monthLabel(s.year, s.month)} a Excel`}
                        onClick={async () => {
                          setExporting(s.id)
                          try { await schedulesApi.exportExcel(s.id) } catch { setError('No se pudo exportar.') } finally { setExporting(null) }
                        }}
                        className="mr-3 rounded-md border border-slate-300 bg-surface px-2 py-1 text-xs font-medium text-slate-600 max-sm:min-h-11 max-sm:min-w-11 hover:bg-slate-100 disabled:opacity-50">
                  {exporting === s.id ? '…' : 'Excel'}
                </button>
                <DownloadButton label="PDF" ariaLabel={`Exportar ${monthLabel(s.year, s.month)} a PDF`}
                                download={() => schedulesApi.exportPdf(s.id)} onError={() => setError('No se pudo exportar.')}
                                className="mr-3 -ml-1 rounded-md border border-slate-300 bg-surface px-2 py-1 text-xs font-medium text-slate-600 max-sm:min-h-11 max-sm:min-w-11 hover:bg-slate-100 disabled:opacity-50" />
              </li>
            ))}
          </ul>
        )}
      </Card>
    </div>
  )
}
