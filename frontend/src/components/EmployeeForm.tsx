import { useState, type FormEvent } from 'react'
import type { EmployeeInput } from '../services/employees'
import type { Role } from '../types/auth'
import type { Branch } from '../types/branch'
import type { StaffType, WorkData } from '../types/employee'
import { useAuth } from '../hooks/useAuth'
import { todayIso } from '../utils/dates'
import { Alert, Button, Field, SelectField } from './ui'

const EMAIL_RE = /^[^\s@]+@[^\s@]+\.[^\s@]+$/
const emptyWork: WorkData = { employeeCode: null, position: null, phone: null, hireDate: null, weeklyHours: null, notes: null, floater: false, staffType: 'REGULAR' }

interface Props {
  initial?: Partial<EmployeeInput>
  withEmail: boolean
  namesEditable?: boolean
  roleEditable?: boolean
  submitLabel: string
  onSubmit: (input: EmployeeInput) => Promise<void>
  serverErrors?: Record<string, string>
  serverMessage?: string | null
  /** Si se indica, se elige la sucursal base (alta de empleado). */
  branches?: Branch[]
  initialBranchId?: number
}

export default function EmployeeForm({
  initial, withEmail, namesEditable = true, roleEditable = true, submitLabel, onSubmit, serverErrors = {}, serverMessage,
  branches, initialBranchId,
}: Props) {
  const isOwner = useAuth().me?.role === 'OWNER'
  const activeBranches = branches?.filter((b) => b.active) ?? []
  const [branchId, setBranchId] = useState<number | undefined>(initialBranchId ?? activeBranches[0]?.id)
  const [firstName, setFirstName] = useState(initial?.firstName ?? '')
  const [lastName, setLastName] = useState(initial?.lastName ?? '')
  const [email, setEmail] = useState(initial?.email ?? '')
  const [role, setRole] = useState<Role>(initial?.role ?? 'EMPLOYEE')
  const [work, setWork] = useState<WorkData>({ ...emptyWork, ...initial?.work })
  const [errors, setErrors] = useState<Record<string, string>>({})
  const [busy, setBusy] = useState(false)

  const allErrors = { ...serverErrors, ...errors }
  const w = (k: keyof WorkData) => (e: { target: { value: string } }) =>
    setWork({ ...work, [k]: e.target.value === '' ? null : k === 'weeklyHours' ? Number(e.target.value) : e.target.value })

  function validate() {
    const v: Record<string, string> = {}
    if (!firstName.trim()) v.firstName = 'Obligatorio'
    if (!lastName.trim()) v.lastName = 'Obligatorio'
    if (withEmail && !EMAIL_RE.test(email)) v.email = 'Correo inválido'
    if (work.weeklyHours != null && (work.weeklyHours < 0 || work.weeklyHours > 168)) v['work.weeklyHours'] = 'Entre 0 y 168'
    if (work.hireDate && work.hireDate > todayIso()) v['work.hireDate'] = 'No puede ser futura'
    return v
  }

  async function submit(e: FormEvent) {
    e.preventDefault()
    const v = validate()
    setErrors(v)
    if (Object.keys(v).length) return
    setBusy(true)
    try {
      await onSubmit({ firstName, lastName, role, work, ...(withEmail ? { email } : {}), ...(branches ? { branchId } : {}) })
    } finally {
      setBusy(false)
    }
  }

  return (
    <form onSubmit={submit} className="space-y-4" noValidate>
      {serverMessage && <Alert>{serverMessage}</Alert>}
      <div className="grid gap-4 sm:grid-cols-2">
        <Field label="Nombre" name="firstName" value={firstName} disabled={!namesEditable}
               onChange={(e) => setFirstName(e.target.value)} error={allErrors.firstName} />
        <Field label="Apellido" name="lastName" value={lastName} disabled={!namesEditable}
               onChange={(e) => setLastName(e.target.value)} error={allErrors.lastName} />
      </div>
      {!namesEditable && (
        <p className="text-sm text-slate-600">Esta persona también pertenece a otra empresa: su nombre lo administra su propia cuenta.</p>
      )}
      {withEmail && (
        <Field label="Correo electrónico" name="email" type="email" value={email}
               onChange={(e) => setEmail(e.target.value)} error={allErrors.email} />
      )}
      <div className="space-y-1">
        <label htmlFor="role" className="block text-sm font-medium text-slate-700">Rol</label>
        <select id="role" value={role} disabled={!roleEditable || role === 'OWNER' || (!isOwner && role === 'MANAGER')}
                onChange={(e) => setRole(e.target.value as Role)}
                className="block w-full rounded-lg border border-slate-300 bg-surface px-3 py-2 text-sm disabled:bg-slate-100">
          {role === 'OWNER' && <option value="OWNER">Dueño</option>}
          <option value="EMPLOYEE">Empleado</option>
          <option value="MANAGER" disabled={!isOwner}>Encargado{isOwner ? '' : ' (solo el dueño)'}</option>
        </select>
        {!isOwner && <p className="text-sm text-slate-600">Solo el dueño de la empresa puede dar el rol de encargado.</p>}
      </div>
      {branches && (
        <SelectField label="Sucursal" name="branchId" value={branchId ?? ''} onChange={(e) => setBranchId(Number(e.target.value))}
                     error={allErrors.branchId}>
          {activeBranches.map((b) => <option key={b.id} value={b.id}>{b.name}</option>)}
        </SelectField>
      )}
      <div className="space-y-1">
        <SelectField label="Tipo de empleado" name="staffType" value={work.staffType}
                     onChange={(e) => { const t = e.target.value as StaffType; setWork({ ...work, staffType: t, floater: t === 'FLOATER' }) }}>
          <option value="REGULAR">Común (personal de la sucursal)</option>
          <option value="FLOATER">Franquero</option>
          <option value="REINFORCEMENT">Refuerzo</option>
          <option value="TRIAL">Vendedor a prueba</option>
        </SelectField>
        <p className="text-sm text-slate-600">Franqueros, refuerzos y vendedores a prueba rotan: se pueden agregar a la planilla de cualquier sucursal.</p>
      </div>
      <fieldset className="space-y-4 border-t border-slate-200 pt-4">
        <legend className="pr-2 text-sm font-semibold text-slate-700">Datos laborales (opcionales)</legend>
        <div className="grid gap-4 sm:grid-cols-2">
          <Field label="Código de empleado" name="employeeCode" value={work.employeeCode ?? ''} onChange={w('employeeCode')} error={allErrors['work.employeeCode']} />
          <Field label="Teléfono" name="phone" type="tel" value={work.phone ?? ''} onChange={w('phone')} error={allErrors['work.phone']} />
          <Field label="Fecha de ingreso" name="hireDate" type="date" value={work.hireDate ?? ''} onChange={w('hireDate')} error={allErrors['work.hireDate']} />
          <Field label="Horas semanales pactadas" name="weeklyHours" type="number" min={0} max={168} step="0.5"
                 value={work.weeklyHours ?? ''} onChange={w('weeklyHours')} error={allErrors['work.weeklyHours']} />
        </div>
        <div className="space-y-1">
          <label htmlFor="notes" className="block text-sm font-medium text-slate-700">Observaciones</label>
          <textarea id="notes" rows={3} value={work.notes ?? ''} onChange={w('notes')} maxLength={2000}
                    className="block w-full rounded-lg border border-slate-300 bg-surface px-3 py-2 text-sm" />
        </div>
      </fieldset>
      <Button type="submit" disabled={busy}>{busy ? 'Guardando…' : submitLabel}</Button>
    </form>
  )
}
