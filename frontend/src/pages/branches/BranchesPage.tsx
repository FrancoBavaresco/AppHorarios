import { useEffect, useState, type FormEvent } from 'react'
import { Link } from 'react-router-dom'
import { Alert, Button, Card, Field } from '../../components/ui'
import { ApiError } from '../../services/api'
import { branchesApi } from '../../services/branches'
import { currentMonth } from '../../components/MonthNav'
import { schedulesApi } from '../../services/schedules'
import type { Branch, BranchInput } from '../../types/branch'
import type { ScheduleSummary } from '../../types/schedule'
import { monthName, pad, todayIso } from '../../utils/dates'
import { hoursLabel, openingOn } from '../../utils/openingHours'
import { StatusPill } from './BranchSchedules'

/** Sucursales de la empresa: elegir una para ver sus horarios, personal, estadísticas e historial. */
export default function BranchesPage() {
  const [branches, setBranches] = useState<Branch[] | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [adding, setAdding] = useState(false)

  const load = () => branchesApi.list().then(setBranches).catch(() => setError('No se pudieron cargar las sucursales.'))
  useEffect(() => { load() }, [])

  // Estado del horario de este mes en cada tarjeta (null = todavía no se sabe)
  const { year, month } = currentMonth()
  const [schedules, setSchedules] = useState<ScheduleSummary[] | null>(null)
  useEffect(() => { schedulesApi.list().then(setSchedules).catch(() => {}) }, [])

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h1 className="text-2xl font-bold">Sucursales</h1>
        {!adding && <Button onClick={() => setAdding(true)}>Nueva sucursal</Button>}
      </div>
      {error && <Alert>{error}</Alert>}

      {adding && (
        <Card>
          <BranchForm submitLabel="Crear sucursal" onCancel={() => setAdding(false)}
                      onSubmit={async (input) => { await branchesApi.create(input); setAdding(false); await load() }} />
        </Card>
      )}

      {!branches ? <p className="text-slate-500">Cargando…</p> : (
        <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
          {branches.map((b) => {
            const s = schedules?.find((x) => x.branchId === b.id && x.year === year && x.month === month)
            return (
            <div key={b.id}
                  className={`relative flex flex-col rounded-xl border bg-surface p-5 shadow-sm transition hover:border-indigo-300 hover:shadow ${b.active ? 'border-slate-200' : 'border-dashed border-slate-300 opacity-70'}`}>
              <div className="flex items-start justify-between gap-2">
                {/* el enlace cubre toda la tarjeta; el acceso al mes queda por encima */}
                <h2 className="text-lg font-semibold"><Link to={`/branches/${b.id}`} className="after:absolute after:inset-0 after:rounded-xl">{b.name}</Link></h2>
                {!b.active && <span className="rounded-full bg-slate-100 px-2 py-0.5 text-xs text-slate-500">Inactiva</span>}
              </div>
              <p className="mt-1 text-sm text-slate-500">{b.address ?? 'Sin dirección'}</p>
              {b.active && (
                <p className="text-sm text-slate-500">
                  {b.openingHours ? <>Hoy {hoursLabel(openingOn(b.openingHours, todayIso()).hours)} · <Link to={`/branches/${b.id}?tab=hours`} aria-label={`Cambiar el horario de ${b.name}`} className="relative link">Cambiar</Link></>
                    : <Link to={`/branches/${b.id}?tab=hours`} className="relative link">Definir horario de apertura</Link>}
                </p>
              )}
              <p className="mt-4 text-sm"><span className="text-2xl font-bold text-indigo-600">{b.employees}</span> empleados</p>
              {schedules && (b.active || s) && (
                <div className="mt-4 flex flex-wrap items-center justify-between gap-2 border-t border-slate-200 pt-3 text-sm">
                  <span className="flex items-center gap-2 text-slate-600"><span className="capitalize">{monthName(month)}</span>
                    {s ? <StatusPill s={s} /> : <span className="rounded-full bg-slate-100 px-2 py-0.5 text-xs font-medium text-slate-600 ring-1 ring-slate-200">Sin crear</span>}</span>
                  <Link to={s ? `/schedules/${s.id}` : `/schedules?month=${year}-${pad(month)}`} className="relative font-medium link">
                    {s ? 'Abrir' : 'Crear'} {monthName(month)}
                  </Link>
                </div>
              )}
            </div>
            )
          })}
        </div>
      )}
      <p className="text-sm text-slate-600">
        Los franqueros no pertenecen a una sola sucursal para planificar: aparecen en los calendarios de todas.
        Las rotaciones se registran desde la ficha de cada empleado («Trasladar de sucursal»).
      </p>
    </div>
  )
}

export function BranchForm({ initial, submitLabel, onSubmit, onCancel }: {
  initial?: Branch
  submitLabel: string
  onSubmit: (input: BranchInput) => Promise<void>
  onCancel: () => void
}) {
  const [name, setName] = useState(initial?.name ?? '')
  const [address, setAddress] = useState(initial?.address ?? '')
  const [minStaff, setMinStaff] = useState(String(initial?.minStaff ?? 2))
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  async function submit(e: FormEvent) {
    e.preventDefault()
    if (!name.trim()) return setError('Indicá el nombre de la sucursal.')
    const min = Number(minStaff)
    if (!Number.isInteger(min) || min < 1 || min > 50) return setError('El mínimo de personas va de 1 a 50.')
    setBusy(true)
    setError(null)
    try {
      await onSubmit({ name: name.trim(), address: address.trim() || null, minStaff: min })
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'No se pudo conectar con el servidor.')
      setBusy(false)
    }
  }

  return (
    <form onSubmit={submit} className="space-y-4" noValidate>
      {error && <Alert>{error}</Alert>}
      <div className="grid gap-4 sm:grid-cols-2">
        <Field label="Nombre" name="name" value={name} maxLength={100} onChange={(e) => setName(e.target.value)} />
        <Field label="Dirección (opcional)" name="address" value={address} maxLength={255} onChange={(e) => setAddress(e.target.value)} />
        <div>
          <Field label="Mínimo de personas a la vez" name="minStaff" type="number" min={1} max={50} value={minStaff} onChange={(e) => setMinStaff(e.target.value)} />
          <p className="mt-1 text-sm text-slate-600">
            {Number(minStaff) === 1 ? 'Está bien que haya una sola persona: no se avisa.' : 'Las alertas avisan cuando en algún horario hay menos.'}
          </p>
        </div>
      </div>
      <div className="flex items-center gap-3">
        <Button type="submit" disabled={busy}>{busy ? 'Guardando…' : submitLabel}</Button>
        <button type="button" onClick={onCancel} className="text-sm text-slate-500 hover:underline">Cancelar</button>
      </div>
    </form>
  )
}
