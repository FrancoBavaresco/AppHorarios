import { useCallback, useEffect, useState } from 'react'
import ImportClockForm from '../../components/hours/ImportClockForm'
import OvertimeForm from '../../components/hours/OvertimeForm'
import OvertimeList from '../../components/hours/OvertimeList'
import WorkSheetTable from '../../components/hours/WorkSheetTable'
import MonthNav, { currentMonth, type YearMonth } from '../../components/MonthNav'
import { Alert, Button } from '../../components/ui'
import { useAuth } from '../../hooks/useAuth'
import { branchesApi } from '../../services/branches'
import { employeesApi } from '../../services/employees'
import { overtimeApi, workRecordsApi } from '../../services/hours'
import type { Overtime, OvertimeStatus, WorkSheet } from '../../types/hours'
import { isoDate, lastDayOfMonth } from '../../utils/dates'
import { manages } from '../../types/auth'
import { fullName } from '../../utils/format'

type Tab = 'approve' | 'overtime' | 'worked' | 'mine'
type Option = { id: number; name: string }
const NO_BRANCHES: Option[] = []

const selectCls = 'rounded-lg border border-slate-300 bg-surface px-3 py-2 text-sm'

/** RF-07 y horas registradas (RF-08). Empleado: sus pedidos y sus horas. Encargado: aprobación, carga, fichajes e importación. */
export default function HoursPage() {
  const { me } = useAuth()
  const isManager = manages(me?.role)
  const [tab, setTab] = useState<Tab>(isManager ? 'approve' : 'mine')
  const [employees, setEmployees] = useState<Option[]>([])
  const [branchList, setBranches] = useState<Option[] | null>(null)
  const branches = branchList ?? NO_BRANCHES
  const [pendingCount, setPendingCount] = useState(0)

  useEffect(() => {
    branchesApi.list().then((l) => setBranches(l.filter((b) => b.active).map((b) => ({ id: b.id, name: b.name })))).catch(() => setBranches([]))
    if (!isManager) return
    employeesApi.list(true).then((l) => setEmployees(l.filter((e) => e.role === 'EMPLOYEE').map((e) => ({ id: e.id, name: fullName(e) + (e.status === 'INACTIVE' ? ' (baja)' : '') })))).catch(() => {})
  }, [isManager])

  const refreshCount = useCallback(() => {
    if (isManager) overtimeApi.search({ status: 'PENDING' }).then((l) => setPendingCount(l.length)).catch(() => {})
  }, [isManager])
  useEffect(() => { refreshCount() }, [refreshCount])

  const tabs: [Tab, string][] = isManager
    ? [['approve', `Para aprobar (${pendingCount})`], ['overtime', 'Horas extras'], ['worked', 'Horas trabajadas']]
    : [['mine', 'Horas extras'], ['worked', 'Horas registradas']]

  return (
    <div className="space-y-4">
      <h1 className="text-2xl font-bold">Horas</h1>
      <div className="flex gap-1 overflow-x-auto border-b border-slate-200 text-sm" role="tablist">
        {tabs.map(([k, label]) => (
          <button key={k} role="tab" aria-selected={tab === k} onClick={() => setTab(k)}
                  className={`whitespace-nowrap px-4 py-2.5 font-medium ${tab === k ? 'border-b-2 border-indigo-600 text-indigo-700' : 'text-slate-500'}`}>
            {label}
          </button>
        ))}
      </div>
      {tab === 'approve' && <ManagerOvertime fixedStatus="PENDING" employees={employees} branches={branches} onChange={refreshCount} />}
      {tab === 'overtime' && <ManagerOvertime employees={employees} branches={branches} onChange={refreshCount} />}
      {tab === 'worked' && (!isManager ? <MyWorked /> : branchList ? <ManagerWorked employees={employees} branches={branches} /> : <p className="text-slate-500">Cargando…</p>)}
      {tab === 'mine' && <MyOvertime branches={branches} />}
    </div>
  )
}

function MyOvertime({ branches }: { branches: Option[] }) {
  const [items, setItems] = useState<Overtime[] | null>(null)
  const [error, setError] = useState(false)
  const [open, setOpen] = useState(false)
  const load = useCallback(() => { overtimeApi.mine().then(setItems).catch(() => setError(true)) }, [])
  useEffect(() => { load() }, [load])
  const approved = (items ?? []).filter((o) => o.status === 'APPROVED').reduce((a, o) => a + o.hours, 0)

  return (
    <div className="max-w-3xl space-y-3">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <p className="text-sm text-slate-600">Aprobadas en total: <span className="font-semibold">{Math.round(approved * 10) / 10} h</span></p>
        <Button onClick={() => setOpen(true)}>Pedir horas extras</Button>
      </div>
      {error && <Alert>No se pudieron cargar tus horas extras.</Alert>}
      {!items ? <p className="text-slate-500">Cargando…</p> : (
        <OvertimeList items={items} empty="Todavía no pediste horas extras." onChange={load} />
      )}
      {open && <OvertimeForm mode="request" branches={branches} onDone={load} onClose={() => setOpen(false)} />}
    </div>
  )
}

function ManagerOvertime({ fixedStatus, employees, branches, onChange }: {
  fixedStatus?: OvertimeStatus; employees: Option[]; branches: Option[]; onChange: () => void
}) {
  const [status, setStatus] = useState<OvertimeStatus | ''>('')
  const [person, setPerson] = useState<number | ''>('')
  const [branchId, setBranchId] = useState<number | ''>('')
  const [items, setItems] = useState<Overtime[] | null>(null)
  const [error, setError] = useState(false)
  const [open, setOpen] = useState(false)

  const load = useCallback(() => {
    overtimeApi.search({ status: fixedStatus ?? (status || undefined), membershipId: person || undefined, branchId: branchId || undefined })
      .then(setItems).catch(() => setError(true))
    onChange()
  }, [fixedStatus, status, person, branchId, onChange])
  useEffect(() => { load() }, [load])

  const total = (items ?? []).filter((o) => o.status === 'APPROVED').reduce((a, o) => a + o.hours, 0)
  return (
    <div className="max-w-4xl space-y-3">
      <div className="flex flex-wrap items-end gap-2">
        {!fixedStatus && (
          <select aria-label="Estado" value={status} onChange={(e) => setStatus(e.target.value as OvertimeStatus | '')} className={selectCls}>
            <option value="">Todos los estados</option>
            <option value="PENDING">Pendientes</option>
            <option value="APPROVED">Aprobadas</option>
            <option value="REJECTED">Rechazadas</option>
            <option value="CANCELLED">Canceladas</option>
          </select>
        )}
        <select aria-label="Empleado" value={person} onChange={(e) => setPerson(e.target.value ? Number(e.target.value) : '')} className={selectCls}>
          <option value="">Todos los empleados</option>
          {employees.map((x) => <option key={x.id} value={x.id}>{x.name}</option>)}
        </select>
        {branches.length > 1 && (
          <select aria-label="Sucursal" value={branchId} onChange={(e) => setBranchId(e.target.value ? Number(e.target.value) : '')} className={selectCls}>
            <option value="">Todas las sucursales</option>
            {branches.map((b) => <option key={b.id} value={b.id}>{b.name}</option>)}
          </select>
        )}
        <div className="ml-auto"><Button onClick={() => setOpen(true)}>Cargar horas extras</Button></div>
      </div>
      {!fixedStatus && items && <p className="text-sm text-slate-600">Aprobadas en la lista: <span className="font-semibold">{Math.round(total * 10) / 10} h</span></p>}
      {error && <Alert>No se pudieron cargar las horas extras.</Alert>}
      {!items ? <p className="text-slate-500">Cargando…</p> : (
        <OvertimeList items={items} showName onChange={load}
                      empty={fixedStatus ? 'No hay pedidos esperando aprobación.' : 'No hay horas extras con estos filtros.'} />
      )}
      {open && <OvertimeForm mode="record" employees={employees} branches={branches} onDone={load} onClose={() => setOpen(false)} />}
    </div>
  )
}

const monthRange = (m: YearMonth) => [isoDate(m.year, m.month, 1), lastDayOfMonth(m.year, m.month)] as const

function ManagerWorked({ employees, branches }: { employees: Option[]; branches: Option[] }) {
  const [month, setMonth] = useState<YearMonth>(currentMonth())
  // Con varias sucursales abre en la primera: todas juntas pueden ser miles de turnos
  const [branchId, setBranchId] = useState<number | ''>(branches.length > 1 ? branches[0].id : '')
  const [person, setPerson] = useState<number | ''>('')
  const [sheet, setSheet] = useState<WorkSheet | null>(null)
  const [error, setError] = useState(false)
  const [importing, setImporting] = useState(false)

  const load = useCallback(() => {
    const [from, to] = monthRange(month)
    workRecordsApi.sheet(from, to, branchId || undefined, person || undefined).then(setSheet).catch(() => setError(true))
  }, [month, branchId, person])
  useEffect(() => { load() }, [load])

  return (
    <div className="space-y-3">
      <div className="flex flex-wrap items-center gap-2">
        <MonthNav value={month} onChange={setMonth} />
        {branches.length > 1 && (
          <select aria-label="Sucursal" value={branchId} onChange={(e) => setBranchId(e.target.value ? Number(e.target.value) : '')} className={selectCls}>
            <option value="">Todas las sucursales</option>
            {branches.map((b) => <option key={b.id} value={b.id}>{b.name}</option>)}
          </select>
        )}
        <select aria-label="Empleado" value={person} onChange={(e) => { setPerson(e.target.value ? Number(e.target.value) : ''); if (e.target.value) setBranchId('') }} className={selectCls}>
          <option value="">Todos los empleados</option>
          {employees.map((x) => <option key={x.id} value={x.id}>{x.name}</option>)}
        </select>
        <button onClick={() => setImporting(true)} className="ml-auto rounded-lg border border-slate-300 bg-surface px-3 py-2 text-sm font-medium hover:bg-slate-50">
          Importar fichajes (CSV)
        </button>
      </div>
      <p className="text-sm text-slate-600">
        Las horas llegan de los fichajes de cada persona (entrada y salida desde el inicio), de un archivo importado o de tu carga manual,
        y se comparan con los turnos publicados.
      </p>
      {error && <Alert>No se pudo cargar la planilla.</Alert>}
      {!sheet ? <p className="text-slate-500">Cargando…</p> : (
        <WorkSheetTable key={`${sheet.from}|${branchId}|${person}`} sheet={sheet} editable showName employees={employees} onChange={load} />
      )}
      {importing && <ImportClockForm onDone={load} onClose={() => setImporting(false)} />}
    </div>
  )
}

function MyWorked() {
  const [month, setMonth] = useState<YearMonth>(currentMonth())
  const [sheet, setSheet] = useState<WorkSheet | null>(null)
  const [error, setError] = useState(false)
  useEffect(() => {
    const [from, to] = monthRange(month)
    workRecordsApi.mine(from, to).then(setSheet).catch(() => setError(true))
  }, [month])
  return (
    <div className="max-w-3xl space-y-3">
      <MonthNav value={month} onChange={setMonth} />
      <p className="text-sm text-slate-600">Tus fichajes y las horas que registró el encargado, frente a tus turnos publicados. Si algo no coincide, avisale.</p>
      {error && <Alert>No se pudieron cargar tus horas.</Alert>}
      {!sheet ? <p className="text-slate-500">Cargando…</p> : <WorkSheetTable sheet={sheet} editable={false} showName={false} onChange={() => {}} />}
    </div>
  )
}
