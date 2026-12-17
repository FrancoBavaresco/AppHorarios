import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { roleLabel } from '../../components/EmployeeBadges'
import { Alert, Card } from '../../components/ui'
import { employeesApi } from '../../services/employees'
import { joinAdminApi } from '../../services/join'
import type { Employee } from '../../types/employee'
import { fullName } from '../../utils/format'

function Stat({ label, value, hint }: { label: string; value: number; hint?: string }) {
  return (
    <Card className="p-4">
      <p className="text-sm text-slate-500">{label}</p>
      <p className="mt-1 text-3xl font-bold tabular-nums">{value}</p>
      {hint && <p className="mt-1 text-xs text-slate-400">{hint}</p>}
    </Card>
  )
}

/** Panel del encargado (Fase 2): estado del plantel. Se amplía con cobertura y solicitudes en fases siguientes. */
export default function ManagerPanel() {
  const [employees, setEmployees] = useState<Employee[] | null>(null)
  const [error, setError] = useState(false)
  const [joinPending, setJoinPending] = useState(0)

  useEffect(() => {
    employeesApi.list(true).then(setEmployees).catch(() => setError(true))
    joinAdminApi.pending().then((r) => setJoinPending(r.length)).catch(() => {})
  }, [])

  if (error) return <Alert>No se pudo cargar el resumen del plantel.</Alert>
  if (!employees) return <p className="text-slate-500">Cargando…</p>

  const active = employees.filter((e) => e.status === 'ACTIVE')
  const invited = employees.filter((e) => e.status === 'INVITED')
  const inactive = employees.filter((e) => e.status === 'INACTIVE')
  const managers = employees.filter((e) => e.role === 'MANAGER' && e.status !== 'INACTIVE')
  const incomplete = employees.filter((e) => e.status !== 'INACTIVE' && e.role === 'EMPLOYEE' && (!e.position || e.weeklyHours == null))
  const weeklyHours = active.reduce((sum, e) => sum + (e.weeklyHours ?? 0), 0)

  return (
    <div className="space-y-6">
      {joinPending > 0 && (
        <Link to="/employees" className="block rounded-xl border border-amber-200 bg-amber-50 px-4 py-3 text-sm text-amber-900 hover:bg-amber-100">
          {joinPending === 1 ? 'Hay 1 persona que pidió sumarse' : `Hay ${joinPending} personas que pidieron sumarse`} con el link de la empresa.
          <span className="ml-1 font-semibold">Revisar →</span>
        </Link>
      )}
      <div className="grid grid-cols-2 gap-4 lg:grid-cols-4">
        <Stat label="Empleados activos" value={active.length} />
        <Stat label="Invitaciones pendientes" value={invited.length} />
        <Stat label="Encargados" value={managers.length} />
        <Stat label="Horas semanales pactadas" value={weeklyHours} hint="Suma de los activos" />
      </div>

      <div className="grid gap-4 lg:grid-cols-2">
        <Card>
          <div className="mb-3 flex items-center justify-between">
            <h2 className="font-semibold">Pendientes de aceptar invitación</h2>
            <Link to="/employees/new" className="text-sm font-medium text-indigo-600 hover:underline">Invitar</Link>
          </div>
          {invited.length === 0 ? <p className="text-sm text-slate-500">No hay invitaciones pendientes.</p> : (
            <ul className="divide-y divide-slate-100 text-sm">
              {invited.map((e) => (
                <li key={e.id} className="flex justify-between gap-2 py-2">
                  <Link to={`/employees/${e.id}`} className="font-medium text-indigo-700 hover:underline">{fullName(e)}</Link>
                  <span className="truncate text-slate-500">{e.email}</span>
                </li>
              ))}
            </ul>
          )}
        </Card>
        <Card>
          <h2 className="mb-3 font-semibold">Fichas incompletas</h2>
          {incomplete.length === 0 ? <p className="text-sm text-slate-500">Todas las fichas tienen puesto y horas semanales.</p> : (
            <ul className="divide-y divide-slate-100 text-sm">
              {incomplete.map((e) => (
                <li key={e.id} className="flex justify-between gap-2 py-2">
                  <Link to={`/employees/${e.id}`} className="font-medium text-indigo-700 hover:underline">{fullName(e)}</Link>
                  <span className="text-slate-500">
                    {[!e.position && 'sin puesto', e.weeklyHours == null && 'sin horas'].filter(Boolean).join(', ')} · {roleLabel(e.role)}
                  </span>
                </li>
              ))}
            </ul>
          )}
        </Card>
      </div>
      {inactive.length > 0 && (
        <p className="text-sm text-slate-500">
          {inactive.length} {inactive.length === 1 ? 'persona dada de baja conserva' : 'personas dadas de baja conservan'} su historial.{' '}
          <Link to="/employees" className="text-indigo-600 hover:underline">Ver empleados</Link>
        </p>
      )}
    </div>
  )
}
