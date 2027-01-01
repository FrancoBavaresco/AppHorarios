import { useEffect, useMemo, useState } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { roleLabel, StatusBadge } from '../../components/EmployeeBadges'
import JoinPanel from '../../components/JoinPanel'
import { Alert, Card, STAFF_LABEL, StaffTag } from '../../components/ui'
import { useAuth } from '../../hooks/useAuth'
import { branchesApi } from '../../services/branches'
import { employeesApi } from '../../services/employees'
import type { Branch } from '../../types/branch'
import type { Employee, EmployeeStatus } from '../../types/employee'
import { fullName } from '../../utils/format'

type Filter = 'ALL' | EmployeeStatus

export default function EmployeesPage() {
  const [employees, setEmployees] = useState<Employee[] | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [query, setQuery] = useState('')
  const [filter, setFilter] = useState<Filter>('ALL')
  const [showInactive, setShowInactive] = useState(false)
  const [params, setParams] = useSearchParams()
  const branchFilter = params.get('branchId') ?? ''
  const [branches, setBranches] = useState<Branch[]>([])
  const { me } = useAuth()
  const [reload, setReload] = useState(0)

  useEffect(() => { branchesApi.list().then(setBranches).catch(() => {}) }, [])

  useEffect(() => {
    employeesApi.list(showInactive).then(setEmployees).catch(() => setError('No se pudieron cargar los empleados.'))
  }, [showInactive, reload])

  const visible = useMemo(() => {
    const q = query.trim().toLowerCase()
    return (employees ?? []).filter((e) =>
      (filter === 'ALL' || e.status === filter) &&
      (!branchFilter || String(e.branchId) === branchFilter || (branchFilter === 'rotating' && e.staffType !== 'REGULAR') || (branchFilter.startsWith('type:') && e.staffType === branchFilter.slice(5))) &&
      (!q || `${e.firstName} ${e.lastName} ${e.email} ${STAFF_LABEL[e.staffType] ?? ''} ${e.employeeCode ?? ''}`.toLowerCase().includes(q)))
  }, [employees, query, filter, branchFilter])

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h1 className="text-2xl font-bold">Empleados</h1>
        <Link to="/employees/new" className="rounded-lg bg-indigo-600 px-4 py-2 text-sm font-semibold text-white hover:bg-indigo-500 max-sm:py-3">
          Cargar empleado a mano
        </Link>
      </div>

      <JoinPanel branches={branches} companyName={me?.companyName} onApproved={() => setReload((n) => n + 1)} />

      <div className="flex flex-wrap items-center gap-3">
        <input type="search" placeholder="Buscar por nombre, correo, tipo o código" value={query}
               onChange={(e) => setQuery(e.target.value)} aria-label="Buscar empleados"
               className="w-full rounded-lg border border-slate-300 bg-surface px-3 py-2 text-sm sm:w-80" />
        <select value={filter} onChange={(e) => setFilter(e.target.value as Filter)} aria-label="Filtrar por estado"
                className="rounded-lg border border-slate-300 bg-surface px-3 py-2 text-sm">
          <option value="ALL">Todos los estados</option>
          <option value="ACTIVE">Activos</option>
          <option value="INVITED">Invitados</option>
          {showInactive && <option value="INACTIVE">De baja</option>}
        </select>
        {branches.length > 1 && (
          <select value={branchFilter} aria-label="Filtrar por sucursal"
                  onChange={(e) => setParams(e.target.value ? { branchId: e.target.value } : {})}
                  className="rounded-lg border border-slate-300 bg-surface px-3 py-2 text-sm">
            <option value="">Todas las sucursales</option>
            {branches.map((b) => <option key={b.id} value={b.id}>{b.name}</option>)}
            <option value="rotating">Personal que rota</option>
            <option value="type:FLOATER">Solo franqueros</option>
            <option value="type:REINFORCEMENT">Solo refuerzos</option>
            <option value="type:TRIAL">Solo vendedores a prueba</option>
          </select>
        )}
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
                    <th className="px-4 py-3">Sucursal</th>
                    <th className="px-4 py-3">Tipo</th>
                    <th className="px-4 py-3">Rol</th>
                    <th className="px-4 py-3">Estado</th>
                    <th className="px-4 py-3 text-right">Hs/sem</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100">
                  {visible.map((e) => (
                    <tr key={e.id} className="hover:bg-slate-50">
                      <td className="px-4 py-3">
                        <Link to={`/employees/${e.id}`} className="font-medium link">{fullName(e)}</Link>
                        <div className="text-xs text-slate-500">{e.erased ? 'Datos borrados' : e.email}</div>
                        {e.erasureRequestedAt && !e.erased && <div className="text-xs font-medium text-sky-700">Pidió que se borren sus datos</div>}
                      </td>
                      <td className="px-4 py-3">{e.branchName ?? '—'}</td>
                      <td className="px-4 py-3">{e.staffType === 'REGULAR' ? <span className="text-slate-400">Común</span> : <StaffTag type={e.staffType} />}{e.employeeCode && <span className="ml-1 text-xs text-slate-500">#{e.employeeCode}</span>}</td>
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
                        <p className="truncate font-medium">{fullName(e)} <StaffTag type={e.staffType} small /></p>
                        <p className="truncate text-xs text-slate-500">{[e.branchName, roleLabel(e.role)].filter(Boolean).join(' · ')}</p>
                        {e.erasureRequestedAt && !e.erased && <p className="text-xs font-medium text-sky-700">Pidió que se borren sus datos</p>}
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
