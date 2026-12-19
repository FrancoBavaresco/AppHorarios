import { useCallback, useEffect, useState } from 'react'
import { Link, useParams, useSearchParams } from 'react-router-dom'
import { StatusBadge } from '../../components/EmployeeBadges'
import { Alert, Card, Notice, StaffTag } from '../../components/ui'
import { ApiError } from '../../services/api'
import { branchesApi } from '../../services/branches'
import { employeesApi } from '../../services/employees'
import { schedulesApi } from '../../services/schedules'
import type { Branch } from '../../types/branch'
import type { Employee } from '../../types/employee'
import type { BranchHistoryEntry } from '../../types/schedule'
import { formatDateTime, fullName } from '../../utils/format'
import { actionLabels, describeChange } from '../../utils/history'
import BranchSchedules from './BranchSchedules'
import BranchStats from './BranchStats'
import { BranchForm } from './BranchesPage'

type Tab = 'schedules' | 'staff' | 'stats' | 'history'
const tabs: [Tab, string][] = [['schedules', 'Horarios'], ['staff', 'Personal'], ['stats', 'Estadísticas'], ['history', 'Historial']]

/** Una sucursal: sus horarios (crear, copiar, exportar), su personal, estadísticas e historial. */
export default function BranchDetailPage() {
  const id = Number(useParams().id)
  const [params, setParams] = useSearchParams()
  const tab = (params.get('tab') as Tab) || 'schedules'
  const [branch, setBranch] = useState<Branch | null>(null)
  const [editing, setEditing] = useState(false)
  const [message, setMessage] = useState<{ ok: boolean; text: string } | null>(null)

  const reload = useCallback(() => branchesApi.get(id).then(setBranch), [id])
  useEffect(() => {
    reload().catch(() => setMessage({ ok: false, text: 'Sucursal no encontrada.' }))
  }, [reload])

  if (!branch) return message ? <Alert>{message.text}</Alert> : <p className="text-slate-500">Cargando…</p>

  async function toggleActive() {
    if (!branch) return
    if (branch.active && !confirm(`¿Desactivar ${branch.name}? Se conservan sus calendarios e historial.`)) return
    setMessage(null)
    try {
      await branchesApi.setActive(id, !branch.active)
      await reload()
      setMessage({ ok: true, text: branch.active ? 'Sucursal desactivada.' : 'Sucursal reactivada.' })
    } catch (err) {
      setMessage({ ok: false, text: err instanceof ApiError ? err.message : 'Error de conexión.' })
    }
  }

  return (
    <div className="space-y-4">
      <Link to="/branches" className="text-sm text-indigo-600 hover:underline">← Sucursales</Link>
      {editing ? (
        <Card>
          <BranchForm initial={branch} submitLabel="Guardar cambios" onCancel={() => setEditing(false)}
                      onSubmit={async (input) => {
                        await branchesApi.update(id, input)
                        await reload()
                        setEditing(false)
                        setMessage({ ok: true, text: 'Cambios guardados.' })
                      }} />
        </Card>
      ) : (
        <div className="flex flex-wrap items-end justify-between gap-3">
          <div>
            <div className="flex flex-wrap items-center gap-3">
              <h1 className="text-2xl font-bold">{branch.name}</h1>
              {!branch.active && <span className="rounded-full bg-slate-100 px-2 py-0.5 text-xs text-slate-500">Inactiva</span>}
            </div>
            <p className="text-sm text-slate-500">{branch.address ?? 'Sin dirección'} · {branch.employees} empleados</p>
          </div>
          <div className="flex gap-2">
            <button onClick={() => setEditing(true)}
                    className="rounded-lg border border-slate-300 bg-surface px-3 py-1.5 text-sm font-medium hover:bg-slate-50">Editar</button>
            <button onClick={toggleActive}
                    className={`rounded-lg border bg-surface px-3 py-1.5 text-sm font-medium ${branch.active ? 'border-red-300 text-red-700 hover:bg-red-50' : 'border-green-300 text-green-700 hover:bg-green-50'}`}>
              {branch.active ? 'Desactivar' : 'Reactivar'}
            </button>
          </div>
        </div>
      )}

      {message && <Notice ok={message.ok}>{message.text}</Notice>}

      <div className="flex gap-1 overflow-x-auto border-b border-slate-200 text-sm" role="tablist">
        {tabs.map(([k, label]) => (
          <button key={k} role="tab" aria-selected={tab === k} onClick={() => setParams(k === 'schedules' ? {} : { tab: k }, { replace: true })}
                  className={`whitespace-nowrap px-4 py-2.5 font-medium ${tab === k ? 'border-b-2 border-indigo-600 text-indigo-700' : 'text-slate-500 hover:text-slate-800'}`}>
            {label}
          </button>
        ))}
      </div>

      {tab === 'schedules' && <BranchSchedules branch={branch} />}
      {tab === 'staff' && <Staff branch={branch} />}
      {tab === 'stats' && <BranchStats branch={branch} />}
      {tab === 'history' && <History branchId={branch.id} />}
    </div>
  )
}

function Staff({ branch }: { branch: Branch }) {
  const [employees, setEmployees] = useState<Employee[] | null>(null)
  useEffect(() => { employeesApi.list().then(setEmployees).catch(() => setEmployees([])) }, [])
  if (!employees) return <p className="text-slate-500">Cargando…</p>

  const own = employees.filter((e) => e.branchId === branch.id)
  const floaters = employees.filter((e) => e.staffType !== 'REGULAR' && e.status !== 'INACTIVE' && e.branchId !== branch.id)

  const list = (items: Employee[]) => (
    <ul className="divide-y divide-slate-100">
      {items.map((e) => (
        <li key={e.id}>
          <Link to={`/employees/${e.id}`} className="flex items-center justify-between gap-3 px-4 py-3 hover:bg-slate-50">
            <div className="min-w-0">
              <p className="truncate font-medium">{fullName(e)}
                {' '}<StaffTag type={e.staffType} />
              </p>
              <p className="truncate text-xs text-slate-500">
                {[e.weeklyHours != null ? `${e.weeklyHours} h/sem` : null, e.branchId !== branch.id ? `Base: ${e.branchName}` : null].filter(Boolean).join(' · ') || '—'}
              </p>
            </div>
            <StatusBadge status={e.status} />
          </Link>
        </li>
      ))}
    </ul>
  )

  return (
    <div className="space-y-4">
      <Card className="p-0">
        <div className="flex items-center justify-between border-b border-slate-100 px-4 py-3">
          <h2 className="font-semibold">Personal de la sucursal ({own.length})</h2>
          {branch.active && <Link to={`/employees/new?branchId=${branch.id}`} className="text-sm font-medium text-indigo-600 hover:underline">Agregar empleado</Link>}
        </div>
        {own.length === 0 ? <p className="p-4 text-sm text-slate-500">Sin personal asignado.</p> : list(own)}
      </Card>
      <Card className="p-0">
        <div className="border-b border-slate-100 px-4 py-3">
          <h2 className="font-semibold">Personal que rota, de otras sucursales ({floaters.length})</h2>
          <p className="text-xs text-slate-500">Franqueros, refuerzos y vendedores a prueba: se agregan a la planilla de esta sucursal cuando hace falta.</p>
        </div>
        {floaters.length === 0 ? <p className="p-4 text-sm text-slate-500">No hay personal que rote en otras sucursales.</p> : list(floaters)}
      </Card>
      <p className="text-xs text-slate-500">Para rotar a alguien de sucursal, abrí su ficha y usá «Trasladar de sucursal».</p>
    </div>
  )
}

function History({ branchId }: { branchId: number }) {
  const [entries, setEntries] = useState<BranchHistoryEntry[] | null>(null)
  useEffect(() => { schedulesApi.branchHistory(branchId).then(setEntries).catch(() => setEntries([])) }, [branchId])
  if (!entries) return <p className="text-slate-500">Cargando…</p>
  return (
    <Card>
      {entries.length === 0 ? <p className="text-sm text-slate-500">Sin movimientos.</p> : (
        <ol className="space-y-3 border-l border-slate-200 pl-4">
          {entries.map((e, k) => (
            <li key={k} className="text-sm">
              <p>
                <span className="font-medium">{actionLabels[e.action] ?? e.action}</span>
                {e.scheduleLabel && <> · <Link to={`/schedules/${e.scheduleId}`} className="text-indigo-600 hover:underline">{e.scheduleLabel}</Link></>}
                {e.actorName && <span className="text-slate-500"> · por {e.actorName}</span>}
              </p>
              {describeChange(e) && <p className="text-slate-600">{describeChange(e)}</p>}
              <p className="text-xs text-slate-400">{formatDateTime(e.at)}</p>
            </li>
          ))}
        </ol>
      )}
    </Card>
  )
}
