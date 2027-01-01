import { useCallback, useEffect, useState } from 'react'
import { Link, useParams, useSearchParams } from 'react-router-dom'
import { StatusBadge } from '../../components/EmployeeBadges'
import { usePageTitle } from '../../hooks/usePageTitle'
import { Icon } from '../../components/dashboard/icons'
import { confirmAction } from '../../components/confirm'
import { Alert, Button, Card, Field, Modal, Notice, SelectField, STAFF_LABEL, StaffTag } from '../../components/ui'
import { ApiError } from '../../services/api'
import { branchesApi } from '../../services/branches'
import { employeesApi } from '../../services/employees'
import { schedulesApi } from '../../services/schedules'
import type { Branch } from '../../types/branch'
import type { Employee, StaffType } from '../../types/employee'
import { todayIso } from '../../utils/dates'
import type { BranchHistoryEntry } from '../../types/schedule'
import { formatDateTime, fullName } from '../../utils/format'
import { hoursLabel, openingAt } from '../../utils/openingHours'
import { actionLabels, describeChange } from '../../utils/history'
import BranchSchedules from './BranchSchedules'
import BranchHours from './BranchHours'
import BranchStats from './BranchStats'
import { BranchForm } from './BranchesPage'

type Tab = 'schedules' | 'hours' | 'staff' | 'stats' | 'history'
const tabs: [Tab, string][] = [['schedules', 'Horarios'], ['hours', 'Apertura y cierre'], ['staff', 'Personal'], ['stats', 'Estadísticas'], ['history', 'Historial']]

/** Una sucursal: sus horarios (crear, copiar, exportar), su personal, estadísticas e historial. */
export default function BranchDetailPage() {
  const id = Number(useParams().id)
  const [params, setParams] = useSearchParams()
  const tab = (params.get('tab') as Tab) || 'schedules'
  const [branch, setBranch] = useState<Branch | null>(null)
  const [editing, setEditing] = useState(false)
  const [message, setMessage] = useState<{ ok: boolean; text: string } | null>(null)

  usePageTitle(branch?.name)
  const reload = useCallback(() => branchesApi.get(id).then(setBranch), [id])
  useEffect(() => {
    reload().catch(() => setMessage({ ok: false, text: 'Sucursal no encontrada.' }))
  }, [reload])

  if (!branch) return message ? <Alert>{message.text}</Alert> : <p className="text-slate-500">Cargando…</p>

  async function toggleActive() {
    if (!branch) return
    if (branch.active && !(await confirmAction({ title: `¿Desactivar ${branch.name}?`, text: 'Se conservan sus calendarios e historial.', action: 'Desactivar' }))) return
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
      <Link to="/branches" className="text-sm link">← Sucursales</Link>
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
            <p className="text-sm text-slate-500">{branch.address ?? 'Sin dirección'} · {branch.employees} empleados · mínimo {branch.minStaff} {branch.minStaff === 1 ? 'persona' : 'personas a la vez'}{openingAt(branch, todayIso()) ? ` · hoy ${hoursLabel(openingAt(branch, todayIso())!.hours)}` : ''}</p>
          </div>
          <div className="flex gap-2">
            <button onClick={() => setEditing(true)}
                    className="rounded-lg border border-slate-300 bg-surface px-3 py-1.5 text-sm font-medium max-sm:min-h-11 hover:bg-slate-50">Editar</button>
            <button onClick={toggleActive}
                    className={`rounded-lg border bg-surface px-3 py-1.5 text-sm font-medium max-sm:min-h-11 ${branch.active ? 'border-red-300 text-red-700 hover:bg-red-50' : 'border-green-300 text-green-700 hover:bg-green-50'}`}>
              {branch.active ? <span className="flex items-center gap-1.5"><Icon name="trash" className="h-4 w-4" />Desactivar</span> : 'Reactivar'}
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
      {tab === 'hours' && <BranchHours key={branch.id} branch={branch} onSaved={reload} />}
      {tab === 'staff' && <Staff branch={branch} />}
      {tab === 'stats' && <BranchStats branch={branch} />}
      {tab === 'history' && <History branchId={branch.id} />}
    </div>
  )
}

function Staff({ branch }: { branch: Branch }) {
  const [employees, setEmployees] = useState<Employee[] | null>(null)
  const [bringing, setBringing] = useState(false)
  const [done, setDone] = useState<string | null>(null)
  const load = useCallback(() => employeesApi.list().then(setEmployees).catch(() => setEmployees([])), [])
  useEffect(() => { load() }, [load])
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
      {done && <Notice ok>{done}</Notice>}
      <Card className="p-0">
        <div className="flex flex-wrap items-center justify-between gap-2 border-b border-slate-100 px-4 py-3">
          <h2 className="font-semibold">Personal de la sucursal ({own.length})</h2>
          {branch.active && (
            <div className="flex flex-wrap items-center gap-3 text-sm font-medium">
              <button onClick={() => setBringing(true)} className="link">Traer de otra sucursal</button>
              <Link to={`/employees/new?branchId=${branch.id}`} className="link">Agregar empleado nuevo</Link>
            </div>
          )}
        </div>
        {own.length === 0 ? <p className="p-4 text-sm text-slate-500">Sin personal asignado.</p> : list(own)}
      </Card>
      <Card className="p-0">
        <div className="border-b border-slate-100 px-4 py-3">
          <h2 className="font-semibold">Personal que rota, de otras sucursales ({floaters.length})</h2>
          <p className="text-sm text-slate-600">Franqueros, refuerzos y vendedores a prueba: se agregan a la planilla de esta sucursal cuando hace falta.</p>
        </div>
        {floaters.length === 0 ? <p className="p-4 text-sm text-slate-500">No hay personal que rote en otras sucursales.</p> : list(floaters)}
      </Card>
      <p className="text-sm text-slate-600">Con «Traer de otra sucursal» podés trasladar a alguien que ya tiene cuenta, o sumarlo como franquero, refuerzo o vendedor a prueba sin cambiar su sucursal base.</p>
      {bringing && (
        <BringDialog branch={branch}
                     options={employees.filter((e) => e.role === 'EMPLOYEE' && e.status !== 'INACTIVE' && e.branchId !== branch.id)}
                     onDone={async (text) => { await load(); setDone(text) }}
                     onClose={() => setBringing(false)} />
      )}
    </div>
  )
}

type BringMode = 'transfer' | 'rotate'

/**
 * Traer a la sucursal a alguien que ya tiene cuenta: trasladarlo (cambia su sucursal base desde una fecha, con
 * historial) o sumarlo como personal que rota (franquero, refuerzo, a prueba), que se agrega a la planilla de
 * cualquier sucursal sin cambiar su base.
 */
function BringDialog({ branch, options, onDone, onClose }: {
  branch: Branch; options: Employee[]; onDone: (text: string) => Promise<void>; onClose: () => void
}) {
  const [personId, setPersonId] = useState(options[0]?.id ?? 0)
  const person = options.find((e) => e.id === personId)
  const [mode, setMode] = useState<BringMode>('transfer')
  const [startDate, setStartDate] = useState(todayIso())
  const [type, setType] = useState<StaffType>('FLOATER')
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  // Si ya rota, se propone su tipo actual
  useEffect(() => { if (person && person.staffType !== 'REGULAR') setType(person.staffType) }, [person])

  async function go() {
    if (!person) return
    setBusy(true)
    setError(null)
    try {
      if (mode === 'transfer') {
        await branchesApi.transfer(person.id, branch.id, startDate)
        await onDone(`${fullName(person)} pasa a ${branch.name} desde el ${startDate.split('-').reverse().join('/')}.`)
      } else {
        const { firstName, lastName, role, employeeCode, position, phone, hireDate, weeklyHours, notes } = person
        await employeesApi.update(person.id, {
          firstName, lastName, role,
          work: { employeeCode, position, phone, hireDate, weeklyHours, notes, staffType: type, floater: type === 'FLOATER' },
        })
        await onDone(`${fullName(person)} ahora es ${STAFF_LABEL[type]?.toLowerCase()}: lo agregás desde la planilla de ${branch.name} con «Agregar a la planilla».`)
      }
      onClose()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'No se pudo conectar con el servidor.')
      setBusy(false)
    }
  }

  const radio = (value: BringMode, title: string, hint: string) => (
    <label className={`flex cursor-pointer items-start gap-3 rounded-lg border p-3 ${mode === value ? 'border-indigo-500 bg-indigo-50' : 'border-slate-200'}`}>
      <input type="radio" name="mode" className="mt-1" checked={mode === value} onChange={() => setMode(value)} />
      <span><span className="block text-sm font-medium">{title}</span><span className="block text-xs text-slate-500">{hint}</span></span>
    </label>
  )

  return (
    <Modal title={`Traer a ${branch.name}`} onClose={onClose}>
      {options.length === 0 ? (
        <p className="text-sm text-slate-500">No hay empleados activos en otras sucursales.</p>
      ) : (
        <div className="space-y-4">
          {error && <Alert>{error}</Alert>}
          <SelectField label="Empleado" name="personId" value={personId} onChange={(e) => setPersonId(Number(e.target.value))}>
            {options.map((e) => (
              <option key={e.id} value={e.id}>
                {fullName(e)}{e.staffType !== 'REGULAR' ? ` · ${STAFF_LABEL[e.staffType]}` : ''}{e.branchName ? ` (${e.branchName})` : ''}
              </option>
            ))}
          </SelectField>
          {person && (
            <p className="flex flex-wrap items-center gap-2 text-xs text-slate-500">
              Hoy: {person.branchName ?? 'sin sucursal'} <StaffTag type={person.staffType} small />
            </p>
          )}
          <div className="space-y-2">
            {radio('transfer', `Trasladar a ${branch.name}`, 'Cambia su sucursal base desde la fecha elegida. Los turnos ya cargados no se mueven.')}
            {radio('rotate', 'Sumar como franquero, refuerzo o vendedor a prueba', `Sigue con base en ${person?.branchName ?? 'su sucursal'} y lo agregás a la planilla de ${branch.name} cuando haga falta.`)}
          </div>
          {mode === 'transfer' ? (
            <Field label="A partir del" name="startDate" type="date" value={startDate} onChange={(e) => setStartDate(e.target.value)} />
          ) : (
            <SelectField label="Tipo" name="staffType" value={type} onChange={(e) => setType(e.target.value as StaffType)}>
              <option value="FLOATER">Franquero</option>
              <option value="REINFORCEMENT">Refuerzo</option>
              <option value="TRIAL">Vendedor a prueba</option>
            </SelectField>
          )}
          <Button onClick={go} disabled={busy || !person}>
            {busy ? 'Guardando…' : mode === 'transfer' ? 'Trasladar' : 'Guardar'}
          </Button>
        </div>
      )}
    </Modal>
  )
}

function History({ branchId }: { branchId: number }) {
  const [entries, setEntries] = useState<BranchHistoryEntry[] | null>(null)
  const [limit, setLimit] = useState(100)
  useEffect(() => { schedulesApi.branchHistory(branchId, limit).then(setEntries).catch(() => setEntries((prev) => prev ?? [])) }, [branchId, limit])
  if (!entries) return <p className="text-slate-500">Cargando…</p>
  return (
    <Card>
      {entries.length === 0 ? <p className="text-sm text-slate-500">Sin movimientos.</p> : (
        <ol className="space-y-3 border-l border-slate-200 pl-4">
          {entries.map((e, k) => (
            <li key={k} className="text-sm">
              <p>
                <span className="font-medium">{actionLabels[e.action] ?? e.action}</span>
                {e.scheduleLabel && <> · <Link to={`/schedules/${e.scheduleId}`} className="link">{e.scheduleLabel}</Link></>}
                {e.actorName && <span className="text-slate-500"> · por {e.actorName}</span>}
              </p>
              {describeChange(e) && <p className="text-slate-600">{describeChange(e)}</p>}
              <p className="text-xs text-slate-500">{formatDateTime(e.at)}</p>
            </li>
          ))}
        </ol>
      )}
      {entries.length === limit && (
        <button type="button" className="link mt-4 text-sm font-medium" onClick={() => setLimit(limit + 200)}>Ver movimientos anteriores</button>
      )}
    </Card>
  )
}
