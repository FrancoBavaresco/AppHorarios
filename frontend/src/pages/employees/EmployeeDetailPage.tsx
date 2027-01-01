import { useCallback, useEffect, useState, type FormEvent } from 'react'
import { Link, useParams } from 'react-router-dom'
import { roleLabel, StatusBadge } from '../../components/EmployeeBadges'
import EmployeeForm from '../../components/EmployeeForm'
import InviteLinkBox from '../../components/InviteLinkBox'
import { Icon } from '../../components/dashboard/icons'
import { usePageTitle } from '../../hooks/usePageTitle'
import { confirmAction } from '../../components/confirm'
import { Alert, Button, Card, Field, InfoNote, Modal, SelectField, STAFF_LABEL, Tabs } from '../../components/ui'
import { useAuth } from '../../hooks/useAuth'
import { addDays, todayIso } from '../../utils/dates'
import { ApiError } from '../../services/api'
import { branchesApi } from '../../services/branches'
import { employeesApi, type EmployeeInput } from '../../services/employees'
import type { Branch, BranchAssignment } from '../../types/branch'
import type { Employee, HistoryEntry, InvitationLink, StaffType } from '../../types/employee'
import { formatDate, formatDateTime, fullName } from '../../utils/format'

const actionLabels: Record<string, string> = {
  EMPLOYEE_CREATED: 'Alta en la empresa',
  EMPLOYEE_UPDATED: 'Datos modificados',
  EMPLOYEE_DEACTIVATED: 'Dado de baja',
  EMPLOYEE_ACTIVATED: 'Reactivado',
  INVITATION_RESENT: 'Nueva invitación generada',
  INVITATION_ACCEPTED: 'Aceptó la invitación',
  EMPLOYEE_TRANSFERRED: 'Traslado de sucursal',
  TRANSFER_CANCELLED: 'Traslado cancelado',
  OWNERSHIP_TRANSFERRED: 'Cambio de dueño',
  ERASURE_REQUESTED: 'Pidió que se borren sus datos',
  ERASURE_CANCELLED: 'Retiró el pedido de borrar sus datos',
  PERSON_ERASED: 'Datos personales borrados',
}

const fieldLabels: Record<string, string> = {
  name: 'Nombre', role: 'Rol', employeeCode: 'Código', position: 'Puesto', phone: 'Teléfono',
  hireDate: 'Ingreso', weeklyHours: 'Hs/sem', notes: 'Observaciones', email: 'Correo', floater: 'Franquero', staffType: 'Tipo',
}

function describe(details: string | null, action: string) {
  if (!details) return null
  if (action === 'EMPLOYEE_TRANSFERRED' || action === 'TRANSFER_CANCELLED') {
    try {
      const d = JSON.parse(details) as Record<string, string>
      return `${d.from} → ${d.to} desde el ${formatDate(d.startDate)}`
    } catch { return null }
  }
  if (action === 'OWNERSHIP_TRANSFERRED') {
    try {
      const d = JSON.parse(details) as Record<string, string>
      return `${d.from} le pasó el rol a ${d.to}`
    } catch { return null }
  }
  if (action !== 'EMPLOYEE_UPDATED') return null
  try {
    return Object.entries(JSON.parse(details) as Record<string, unknown>)
      .map(([k, v]) => `${fieldLabels[k] ?? k}: ${k === 'staffType' ? STAFF_LABEL[v as StaffType] ?? 'Común' : String(v)}`).join(' · ')
  } catch { return null }
}

export default function EmployeeDetailPage() {
  const id = Number(useParams().id)
  const { me } = useAuth()
  const [employee, setEmployee] = useState<Employee | null>(null)
  usePageTitle(employee && fullName(employee))
  const [history, setHistory] = useState<HistoryEntry[]>([])
  const [editing, setEditing] = useState(false)
  const [invite, setInvite] = useState<InvitationLink | null>(null)
  const [message, setMessage] = useState<{ ok: boolean; text: string } | null>(null)
  const [formErrors, setFormErrors] = useState<Record<string, string>>({})
  const [busy, setBusy] = useState(false)
  const [assignments, setAssignments] = useState<BranchAssignment[]>([])
  const [branches, setBranches] = useState<Branch[]>([])
  const [transferring, setTransferring] = useState(false)
  const [fixingEmail, setFixingEmail] = useState(false)
  const [tab, setTab] = useState<'data' | 'branches' | 'history'>('data')

  const reload = useCallback(async () => {
    const [e, h, a, b] = await Promise.all([employeesApi.get(id), employeesApi.history(id), branchesApi.assignments(id), branchesApi.list()])
    setEmployee(e)
    setHistory(h)
    setAssignments(a)
    setBranches(b)
  }, [id])

  useEffect(() => {
    reload().catch(() => setMessage({ ok: false, text: 'Empleado no encontrado.' }))
  }, [reload])

  if (!employee) return message ? <Alert>{message.text}</Alert> : <p className="text-slate-500">Cargando…</p>
  const isSelf = employee.userId === me?.userId
  // El dueño no lo modifica nadie más; a los encargados solo los administra el dueño
  const canAdmin = !employee.erased && (isSelf || (employee.role === 'EMPLOYEE') || (employee.role === 'MANAGER' && me?.role === 'OWNER'))
  const today = todayIso()
  // Con un traslado programado, hoy sigue en la sucursal anterior
  const [lastMove, before] = assignments
  const scheduled = lastMove && lastMove.startDate > today ? lastMove : null
  const nowIn = scheduled ? assignments.find((a) => a.startDate <= today && (!a.endDate || a.endDate >= today)) : null
  const canCancelMove = canAdmin && !!before && lastMove.startDate >= today

  async function cancelMove() {
    if (!(await confirmAction({
      title: '¿Cancelar el traslado?',
      text: `${employee && fullName(employee)} sigue en ${before.branchName} y no pasa a ${lastMove.branchName}. Los turnos ya cargados no cambian.`,
      action: 'Cancelar traslado',
    }))) return
    run(() => branchesApi.cancelTransfer(id), 'Traslado cancelado.')
  }

  async function run(action: () => Promise<unknown>, okText: string) {
    setBusy(true)
    setMessage(null)
    try {
      await action()
      await reload()
      setMessage({ ok: true, text: okText })
    } catch (err) {
      setMessage({ ok: false, text: err instanceof ApiError ? err.message : 'Error de conexión.' })
    } finally {
      setBusy(false)
    }
  }

  async function save(input: EmployeeInput) {
    setFormErrors({})
    if (employee?.role === 'EMPLOYEE' && input.role === 'MANAGER' && !(await confirmAction({
      title: `¿Hacer encargado a ${fullName(employee)}?`,
      text: 'Los encargados no tienen horario: los turnos que todavía no empezaron van a quedar vacantes y sus francos se quitan. Si después vuelve a ser empleado, no se recuperan solos.',
      action: 'Hacer encargado',
    }))) return
    try {
      await employeesApi.update(id, input)
      await reload()
      setEditing(false)
      setMessage({ ok: true, text: 'Cambios guardados.' })
    } catch (err) {
      if (err instanceof ApiError) {
        setFormErrors(err.fieldErrors)
        setMessage({ ok: false, text: err.message })
      }
    }
  }

  async function toggleActive() {
    if (!employee) return
    if (employee.status !== 'INACTIVE') {
      if (!(await confirmAction({
        title: `¿Dar de baja a ${fullName(employee)}?`,
        text: 'Perderá el acceso, sus turnos futuros quedarán vacantes y se cancelarán sus vacaciones y ausencias pendientes o futuras. Se conserva todo su historial.',
        action: 'Dar de baja',
      }))) return
      run(() => employeesApi.deactivate(id), 'Empleado dado de baja.')
    } else {
      run(() => employeesApi.activate(id), 'Empleado reactivado.')
    }
  }

  async function erase() {
    if (!employee || !(await confirmAction({
      title: `¿Borrar los datos de ${fullName(employee)}?`,
      text: 'Se quitan su nombre, correo, teléfono, fecha de ingreso, notas y motivos de ausencias. Sus turnos y horas quedan como «Persona borrada». No se puede deshacer: si la empresa tiene que conservar registros con su nombre, descargá antes los informes.',
      action: 'Borrar datos',
    }))) return
    run(() => employeesApi.erase(id), 'Datos personales borrados.')
  }

  const btn = 'rounded-lg border px-3 py-1.5 text-sm font-medium disabled:opacity-50 max-sm:min-h-11'

  return (
    <div className="max-w-3xl space-y-4">
      <Link to="/employees" className="text-sm link">← Empleados</Link>
      <div className="flex flex-wrap items-center gap-3">
        <h1 className="text-2xl font-bold">{fullName(employee)}</h1>
        <StatusBadge status={employee.status} />
        <span className="text-sm text-slate-500">{roleLabel(employee.role)}</span>
      </div>

      {message && (message.ok
        ? <div role="status" className="rounded-lg border border-green-200 bg-green-50 px-3 py-2 text-sm text-green-700">{message.text}</div>
        : <Alert>{message.text}</Alert>)}

      <div className="flex flex-wrap gap-2">
        {!editing && canAdmin && <button className={`${btn} border-slate-300 bg-surface hover:bg-slate-50`} onClick={() => { setTab('data'); setEditing(true) }}>Editar</button>}
        {!canAdmin && !employee.erased && (
          <p className="self-center text-sm text-slate-500">
            {employee.role === 'OWNER' ? 'Es el dueño de la empresa: su cuenta no se modifica desde acá.' : 'Solo el dueño de la empresa puede modificar o dar de baja a un encargado.'}
          </p>
        )}
        {canAdmin && employee.status === 'INVITED' && (
          <button className={`${btn} border-indigo-300 bg-surface text-indigo-700 hover:bg-indigo-50`} disabled={busy}
                  onClick={() => run(async () => setInvite(await employeesApi.resendInvitation(id)), 'Nueva invitación generada; la anterior dejó de funcionar.')}>
            Generar nueva invitación
          </button>
        )}
        {canAdmin && employee.status === 'INVITED' && (
          <button className={`${btn} border-slate-300 bg-surface hover:bg-slate-50`} onClick={() => setFixingEmail(true)}>Corregir correo</button>
        )}
        {canAdmin && employee.status !== 'INACTIVE' && branches.filter((b) => b.active).length > 1 && (
          <button className={`${btn} border-slate-300 bg-surface hover:bg-slate-50`} onClick={() => setTransferring(true)}>Trasladar de sucursal</button>
        )}
        {!isSelf && canAdmin && (
          <button disabled={busy} onClick={toggleActive}
                  className={`${btn} ${employee.status === 'INACTIVE' ? 'border-green-300 text-green-700 hover:bg-green-50' : 'border-red-300 text-red-700 hover:bg-red-50'} bg-surface`}>
            {employee.status === 'INACTIVE' ? 'Reactivar' : <span className="flex items-center gap-1.5"><Icon name="trash" className="h-4 w-4" />Dar de baja</span>}
          </button>
        )}
        {!isSelf && canAdmin && employee.status === 'INACTIVE' && (
          <button disabled={busy} onClick={erase} className={`${btn} border-red-300 bg-surface text-red-700 hover:bg-red-50`}>
            <span className="flex items-center gap-1.5"><Icon name="trash" className="h-4 w-4" />Borrar datos</span>
          </button>
        )}
      </div>

      {employee.erased && <InfoNote>Los datos personales de esta persona se borraron. Quedan sus turnos y horas, sin nombre. Si vuelve a trabajar, cargala de nuevo.</InfoNote>}
      {employee.erasureRequestedAt && !employee.erased && canAdmin && (
        <InfoNote>
          Pidió que se borren sus datos el {formatDateTime(employee.erasureRequestedAt)}. {employee.status === 'INACTIVE' ? 'Ya está de baja: podés borrarlos con «Borrar datos».' : 'Si corresponde, dale la baja y después tocá «Borrar datos».'}
        </InfoNote>
      )}

      {invite && <InviteLinkBox link={invite} />}

      <Tabs label="Ficha" value={tab} onChange={setTab} tabs={[['data', 'Datos'], ['branches', 'Sucursales'], ['history', 'Historial']]} />

      {tab === 'data' && <Card>
        {editing ? (
          <>
            <EmployeeForm
              withEmail={false}
              namesEditable={employee.namesEditable}
              roleEditable={!isSelf}
              initial={{ firstName: employee.firstName, lastName: employee.lastName, role: employee.role, work: employee }}
              submitLabel="Guardar cambios"
              onSubmit={save}
              serverErrors={formErrors}
            />
            <button className="mt-3 text-sm text-slate-500 hover:underline" onClick={() => { setEditing(false); setFormErrors({}) }}>Cancelar</button>
          </>
        ) : (
          <dl className="grid gap-x-6 gap-y-3 text-sm sm:grid-cols-2">
            {([
              ['Correo', employee.erased ? '—' : employee.email],
              ['Sucursal', scheduled && nowIn ? `${nowIn.branchName} (desde el ${formatDate(scheduled.startDate)}, ${scheduled.branchName})` : employee.branchName ?? '—'],
              ['Tipo', STAFF_LABEL[employee.staffType] ?? 'Común'],
              ['Código', employee.employeeCode ?? '—'],
              ['Teléfono', employee.phone ?? '—'],
              ['Fecha de ingreso', formatDate(employee.hireDate)],
              ['Horas semanales', employee.weeklyHours ?? '—'],
              ['En la empresa desde', formatDateTime(employee.createdAt)],
            ] as const).map(([k, v]) => (
              <div key={k}><dt className="text-slate-500">{k}</dt><dd className="font-medium">{v}</dd></div>
            ))}
            {employee.notes && <div className="sm:col-span-2"><dt className="text-slate-500">Observaciones</dt><dd className="whitespace-pre-line">{employee.notes}</dd></div>}
          </dl>
        )}
      </Card>}

      {tab === 'branches' && <Card>
        {assignments.length === 0 ? <p className="text-sm text-slate-500">Sin sucursal asignada.</p> : (
          <ul className="divide-y divide-slate-100 text-sm">
            {assignments.map((a, i) => (
              <li key={i} className="flex flex-wrap items-center justify-between gap-2 py-2">
                <Link to={`/branches/${a.branchId}`} className="font-medium link">{a.branchName}</Link>
                <span className="text-slate-500">
                  {a.startDate > today ? <span className="font-medium text-sky-700">programado desde el {formatDate(a.startDate)}</span> : <>{formatDate(a.startDate)} – {a.endDate ? formatDate(a.endDate) : <span className="font-medium text-green-700">actual</span>}</>}
                </span>
                {i === 0 && canCancelMove && <button type="button" disabled={busy} onClick={cancelMove} className="basis-full text-left font-medium link">Cancelar traslado</button>}
              </li>
            ))}
          </ul>
        )}
      </Card>}

      {tab === 'history' && <Card>
        {history.length === 0 ? <p className="text-sm text-slate-500">Sin movimientos.</p> : (
          <ol className="space-y-3 border-l border-slate-200 pl-4">
            {history.map((h, i) => (
              <li key={i} className="text-sm">
                <p><span className="font-medium">{actionLabels[h.action] ?? h.action}</span>
                  {h.actorName && <span className="text-slate-500"> · por {h.actorName}</span>}</p>
                {describe(h.details, h.action) && <p className="text-slate-600">{describe(h.details, h.action)}</p>}
                <p className="text-xs text-slate-500">{formatDateTime(h.at)}</p>
              </li>
            ))}
          </ol>
        )}
      </Card>}

      {fixingEmail && (
        <FixEmailDialog current={employee.email}
                        onSave={async (email) => {
                          setInvite(await employeesApi.changeInvitedEmail(id, email))
                          await reload()
                          setMessage({ ok: true, text: 'Correo corregido. El enlace anterior dejó de funcionar.' })
                        }}
                        onClose={() => setFixingEmail(false)} />
      )}

      {transferring && (
        <TransferDialog current={employee.branchId} branches={branches.filter((b) => b.active)}
                        onTransfer={async (branchId, startDate) => {
                          await branchesApi.transfer(id, branchId, startDate)
                          await reload()
                          setMessage({ ok: true, text: 'Traslado registrado.' })
                        }}
                        onClose={() => setTransferring(false)} />
      )}
    </div>
  )
}

/** Correo mal escrito al invitar: se corrige mientras la persona no aceptó y sale una invitación nueva. */
function FixEmailDialog({ current, onSave, onClose }: { current: string; onSave: (email: string) => Promise<void>; onClose: () => void }) {
  const [email, setEmail] = useState(current)
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  async function go(e: FormEvent) {
    e.preventDefault()
    setBusy(true)
    setError(null)
    try {
      await onSave(email)
      onClose()
    } catch (err) {
      setError(err instanceof ApiError ? err.fieldErrors.email ?? err.message : 'No se pudo conectar con el servidor.')
      setBusy(false)
    }
  }

  return (
    <Modal title="Corregir correo" onClose={onClose}>
      <form onSubmit={go} className="space-y-4" noValidate>
        {error && <Alert>{error}</Alert>}
        <Field label="Correo" name="email" type="email" value={email} onChange={(e) => setEmail(e.target.value)} />
        <p className="text-sm text-slate-600">Se genera una invitación nueva y la anterior deja de funcionar. Sus turnos y datos no cambian.</p>
        <Button type="submit" disabled={busy || !email.trim() || email.trim().toLowerCase() === current}>{busy ? 'Guardando…' : 'Guardar e invitar'}</Button>
      </form>
    </Modal>
  )
}

/** Traslado (rotación) a otra sucursal a partir de una fecha: la asignación anterior se cierra el día previo. */
function TransferDialog({ current, branches, onTransfer, onClose }: {
  current: number | null; branches: Branch[]; onTransfer: (branchId: number, startDate: string) => Promise<void>; onClose: () => void
}) {
  const options = branches.filter((b) => b.id !== current)
  const [branchId, setBranchId] = useState(options[0]?.id ?? 0)
  const [startDate, setStartDate] = useState(todayIso())
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  async function go() {
    setBusy(true)
    setError(null)
    try {
      await onTransfer(branchId, startDate)
      onClose()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'No se pudo conectar con el servidor.')
      setBusy(false)
    }
  }

  return (
    <Modal title="Trasladar de sucursal" onClose={onClose}>
      <div className="space-y-4">
        {error && <Alert>{error}</Alert>}
        <SelectField label="Nueva sucursal" name="branchId" value={branchId} onChange={(e) => setBranchId(Number(e.target.value))}>
          {options.map((b) => <option key={b.id} value={b.id}>{b.name}</option>)}
        </SelectField>
        <Field label="A partir del" name="startDate" type="date" value={startDate} max={addDays(todayIso(), 365)} onChange={(e) => setStartDate(e.target.value)} />
        <p className="text-sm text-slate-600">Desde esa fecha aparece en los calendarios de la nueva sucursal. Los turnos ya cargados no se mueven.</p>
        <Button onClick={go} disabled={busy || !branchId}>{busy ? 'Guardando…' : 'Trasladar'}</Button>
      </div>
    </Modal>
  )
}
