import { useCallback, useEffect, useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { roleLabel, StatusBadge } from '../../components/EmployeeBadges'
import EmployeeForm from '../../components/EmployeeForm'
import InviteLinkBox from '../../components/InviteLinkBox'
import { Alert, Card } from '../../components/ui'
import { useAuth } from '../../hooks/useAuth'
import { ApiError } from '../../services/api'
import { employeesApi, type EmployeeInput } from '../../services/employees'
import type { Employee, HistoryEntry, InvitationLink } from '../../types/employee'
import { formatDate, formatDateTime, fullName } from '../../utils/format'

const actionLabels: Record<string, string> = {
  EMPLOYEE_CREATED: 'Alta en la empresa',
  EMPLOYEE_UPDATED: 'Datos modificados',
  EMPLOYEE_DEACTIVATED: 'Dado de baja',
  EMPLOYEE_ACTIVATED: 'Reactivado',
  INVITATION_RESENT: 'Nueva invitación generada',
  INVITATION_ACCEPTED: 'Aceptó la invitación',
}

const fieldLabels: Record<string, string> = {
  name: 'Nombre', role: 'Rol', employeeCode: 'Código', position: 'Puesto', phone: 'Teléfono',
  hireDate: 'Ingreso', weeklyHours: 'Hs/sem', notes: 'Observaciones', email: 'Correo',
}

function describe(details: string | null, action: string) {
  if (!details || action !== 'EMPLOYEE_UPDATED') return null
  try {
    return Object.entries(JSON.parse(details) as Record<string, unknown>)
      .map(([k, v]) => `${fieldLabels[k] ?? k}: ${String(v)}`).join(' · ')
  } catch { return null }
}

export default function EmployeeDetailPage() {
  const id = Number(useParams().id)
  const { me } = useAuth()
  const [employee, setEmployee] = useState<Employee | null>(null)
  const [history, setHistory] = useState<HistoryEntry[]>([])
  const [editing, setEditing] = useState(false)
  const [invite, setInvite] = useState<InvitationLink | null>(null)
  const [message, setMessage] = useState<{ ok: boolean; text: string } | null>(null)
  const [formErrors, setFormErrors] = useState<Record<string, string>>({})
  const [busy, setBusy] = useState(false)

  const reload = useCallback(async () => {
    const [e, h] = await Promise.all([employeesApi.get(id), employeesApi.history(id)])
    setEmployee(e)
    setHistory(h)
  }, [id])

  useEffect(() => {
    reload().catch(() => setMessage({ ok: false, text: 'Empleado no encontrado.' }))
  }, [reload])

  if (!employee) return message ? <Alert>{message.text}</Alert> : <p className="text-slate-500">Cargando…</p>
  const isSelf = employee.userId === me?.userId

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

  function toggleActive() {
    if (!employee) return
    if (employee.status !== 'INACTIVE') {
      if (!confirm(`¿Dar de baja a ${fullName(employee)}? Perderá el acceso, pero se conserva todo su historial.`)) return
      run(() => employeesApi.deactivate(id), 'Empleado dado de baja.')
    } else {
      run(() => employeesApi.activate(id), 'Empleado reactivado.')
    }
  }

  const btn = 'rounded-lg border px-3 py-1.5 text-sm font-medium disabled:opacity-50'

  return (
    <div className="max-w-3xl space-y-4">
      <Link to="/employees" className="text-sm text-indigo-600 hover:underline">← Empleados</Link>
      <div className="flex flex-wrap items-center gap-3">
        <h1 className="text-2xl font-bold">{fullName(employee)}</h1>
        <StatusBadge status={employee.status} />
        <span className="text-sm text-slate-500">{roleLabel(employee.role)}</span>
      </div>

      {message && (message.ok
        ? <div role="status" className="rounded-lg border border-green-200 bg-green-50 px-3 py-2 text-sm text-green-700">{message.text}</div>
        : <Alert>{message.text}</Alert>)}

      <div className="flex flex-wrap gap-2">
        {!editing && <button className={`${btn} border-slate-300 bg-white hover:bg-slate-50`} onClick={() => setEditing(true)}>Editar</button>}
        {employee.status === 'INVITED' && (
          <button className={`${btn} border-indigo-300 bg-white text-indigo-700 hover:bg-indigo-50`} disabled={busy}
                  onClick={() => run(async () => setInvite(await employeesApi.resendInvitation(id)), 'Nueva invitación generada; la anterior dejó de funcionar.')}>
            Generar nueva invitación
          </button>
        )}
        {!isSelf && (
          <button disabled={busy} onClick={toggleActive}
                  className={`${btn} ${employee.status === 'INACTIVE' ? 'border-green-300 text-green-700 hover:bg-green-50' : 'border-red-300 text-red-700 hover:bg-red-50'} bg-white`}>
            {employee.status === 'INACTIVE' ? 'Reactivar' : 'Dar de baja'}
          </button>
        )}
      </div>

      {invite && <InviteLinkBox link={invite} />}

      <Card>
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
              ['Correo', employee.email],
              ['Código', employee.employeeCode ?? '—'],
              ['Puesto', employee.position ?? '—'],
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
      </Card>

      <Card>
        <h2 className="mb-3 font-semibold">Historial</h2>
        {history.length === 0 ? <p className="text-sm text-slate-500">Sin movimientos.</p> : (
          <ol className="space-y-3 border-l border-slate-200 pl-4">
            {history.map((h, i) => (
              <li key={i} className="text-sm">
                <p><span className="font-medium">{actionLabels[h.action] ?? h.action}</span>
                  {h.actorName && <span className="text-slate-500"> · por {h.actorName}</span>}</p>
                {describe(h.details, h.action) && <p className="text-slate-600">{describe(h.details, h.action)}</p>}
                <p className="text-xs text-slate-400">{formatDateTime(h.at)}</p>
              </li>
            ))}
          </ol>
        )}
      </Card>
    </div>
  )
}
