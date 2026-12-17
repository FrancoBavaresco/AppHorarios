import { useEffect, useMemo, useState } from 'react'
import { Link } from 'react-router-dom'
import { roleLabel, StatusBadge } from '../../components/EmployeeBadges'
import { Alert, Card } from '../../components/ui'
import { employeesApi } from '../../services/employees'
import type { Employee, EmployeeStatus } from '../../types/employee'
import { fullName } from '../../utils/format'

type Filter = 'ALL' | EmployeeStatus

export default function EmployeesPage() {
  const [employees, setEmployees] = useState<Employee[] | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [query, setQuery] = useState('')
  const [filter, setFilter] = useState<Filter>('ALL')
  const [showInactive, setShowInactive] = useState(false)

  useEffect(() => {
    employeesApi.list(showInactive).then(setEmployees).catch(() => setError('No se pudieron cargar los empleados.'))
  }, [showInactive])

  const visible = useMemo(() => {
    const q = query.trim().toLowerCase()
    return (employees ?? []).filter((e) =>
      (filter === 'ALL' || e.status === filter) &&
      (!q || `${e.firstName} ${e.lastName} ${e.email} ${e.position ?? ''} ${e.employeeCode ?? ''}`.toLowerCase().includes(q)))
  }, [employees, query, filter])

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h1 className="text-2xl font-bold">Empleados</h1>
        <Link to="/employees/new" className="rounded-lg bg-indigo-600 px-4 py-2 text-sm font-semibold text-white hover:bg-indigo-500">
          Nuevo empleado
        </Link>
      </div>

      <div className="flex flex-wrap items-center gap-3">
        <input type="search" placeholder="Buscar por nombre, correo, puesto o código" value={query}
               onChange={(e) => setQuery(e.target.value)} aria-label="Buscar empleados"
               className="w-full rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm sm:w-80" />
        <select value={filter} onChange={(e) => setFilter(e.target.value as Filter)} aria-label="Filtrar por estado"
                className="rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm">
          <option value="ALL">Todos los estados</option>
          <option value="ACTIVE">Activos</option>
          <option value="INVITED">Invitados</option>
          {showInactive && <option value="INACTIVE">De baja</option>}
        </select>
        <label className="flex items-center gap-2 text-sm text-slate-600">
          <input type="checkbox" checked={showInactive} onChange={(e) => setShowInactive(e.target.checked)} />
          Incluir dados de baja
        </label>
      </div>

      {error && <Alert>{error}</Alert>}
      {!employees && !error && <p className="text-slate-500">Cargando…</p>}

      {employees && (
        <Card className="overflow-hidden p-0">
          {visible.length === 0 ? (
            <p className="p-6 text-sm text-slate-500">No hay empleados que coincidan.</p>
          ) : (
            <>
              {/* Tabla en pantallas medianas y grandes */}
              <table className="hidden w-full text-sm md:table">
                <thead className="bg-slate-50 text-left text-xs uppercase tracking-wide text-slate-500">
                  <tr>
                    <th className="px-4 py-3">Nombre</th>
                    <th className="px-4 py-3">Puesto</th>
                    <th className="px-4 py-3">Rol</th>
                    <th className="px-4 py-3">Estado</th>
                    <th className="px-4 py-3 text-right">Hs/sem</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100">
                  {visible.map((e) => (
                    <tr key={e.id} className="hover:bg-slate-50">
                      <td className="px-4 py-3">
                        <Link to={`/employees/${e.id}`} className="font-medium text-indigo-700 hover:underline">{fullName(e)}</Link>
                        <div className="text-xs text-slate-500">{e.email}</div>
                      </td>
                      <td className="px-4 py-3">{e.position ?? '—'}{e.employeeCode && <span className="ml-1 text-xs text-slate-400">#{e.employeeCode}</span>}</td>
                      <td className="px-4 py-3">{roleLabel(e.role)}</td>
                      <td className="px-4 py-3"><StatusBadge status={e.status} /></td>
                      <td className="px-4 py-3 text-right tabular-nums">{e.weeklyHours ?? '—'}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
              {/* Lista en celulares */}
              <ul className="divide-y divide-slate-100 md:hidden">
                {visible.map((e) => (
                  <li key={e.id}>
                    <Link to={`/employees/${e.id}`} className="flex items-center justify-between gap-3 px-4 py-3">
                      <div className="min-w-0">
                        <p className="truncate font-medium">{fullName(e)}</p>
                        <p className="truncate text-xs text-slate-500">{e.position ?? roleLabel(e.role)}</p>
                      </div>
                      <StatusBadge status={e.status} />
                    </Link>
                  </li>
                ))}
              </ul>
            </>
          )}
        </Card>
      )}
    </div>
  )
}
