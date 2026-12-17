import { useState, type FormEvent } from 'react'
import { ApiError } from '../../services/api'
import type { PlanEmployee, Shift, ShiftInput, ShiftType } from '../../types/schedule'
import { hhmm, shortDate, weekdayShort } from '../../utils/dates'
import { Alert, Button, Field, Modal, SelectField } from '../ui'

interface Props {
  employees: PlanEmployee[]
  shiftTypes: ShiftType[]
  /** Turno a editar, o valores iniciales para uno nuevo. */
  shift?: Shift
  /** membershipId null = vacante */
  initial: { membershipId: number | null; workDate: string }
  published: boolean
  onSave: (input: ShiftInput) => Promise<void>
  onDelete?: () => Promise<void>
  onClose: () => void
}

export default function ShiftDialog({ employees, shiftTypes, shift, initial, published, onSave, onDelete, onClose }: Props) {
  const usable = shiftTypes.filter((t) => t.active || t.id === shift?.shiftTypeId)
  const [membershipId, setMembershipId] = useState<number | null>(shift ? shift.membershipId : initial.membershipId)
  const vacant = membershipId == null
  const [workDate, setWorkDate] = useState(shift?.workDate ?? initial.workDate)
  const [typeId, setTypeId] = useState<number | null>(shift ? shift.shiftTypeId : usable.find((t) => !t.dayOff)?.id ?? null)
  const pickable = vacant ? usable.filter((t) => !t.dayOff) : usable
  const firstType = usable.find((t) => t.id === typeId)
  const [start, setStart] = useState(shift ? hhmm(shift.startTime) : hhmm(firstType?.defaultStart ?? null))
  const [end, setEnd] = useState(shift ? hhmm(shift.endTime) : hhmm(firstType?.defaultEnd ?? null))
  const [dayOff, setDayOff] = useState(shift?.dayOff ?? false)
  const [notes, setNotes] = useState(shift?.notes ?? '')
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  const overnight = !dayOff && start && end && end <= start

  function pickType(id: number | null) {
    setTypeId(id)
    const t = usable.find((x) => x.id === id)
    if (!t) return
    setDayOff(t.dayOff)
    if (!t.dayOff) {
      setStart(hhmm(t.defaultStart))
      setEnd(hhmm(t.defaultEnd))
    }
  }

  async function run(action: () => Promise<void>) {
    setBusy(true)
    setError(null)
    try {
      await action()
      onClose()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'No se pudo conectar con el servidor.')
    } finally {
      setBusy(false)
    }
  }

  function submit(e: FormEvent) {
    e.preventDefault()
    if (!dayOff && (!start || !end)) return setError('Indicá el horario de inicio y de fin.')
    if (!dayOff && start === end) return setError('El inicio y el fin no pueden ser iguales.')
    if (dayOff && vacant) return setError('Un franco necesita un empleado asignado.')
    run(() => onSave({
      membershipId, workDate, shiftTypeId: typeId, dayOff,
      startTime: dayOff ? null : start, endTime: dayOff ? null : end,
      notes: notes.trim() || null,
    }))
  }

  return (
    <Modal title={shift ? (shift.membershipId == null ? 'Turno vacante' : 'Editar turno') : vacant ? 'Nueva vacante' : 'Nuevo turno'} onClose={onClose}>
      <form onSubmit={submit} className="space-y-4" noValidate>
        {error && <Alert>{error}</Alert>}
        {published && (
          <p className="rounded-lg bg-amber-50 px-3 py-2 text-xs text-amber-800">
            El calendario está publicado: el cambio queda registrado y se notifica al empleado.
          </p>
        )}
        <SelectField label="Empleado" name="membershipId" value={membershipId ?? ''}
                     onChange={(e) => { const v = e.target.value ? Number(e.target.value) : null; setMembershipId(v); if (v == null) setDayOff(false) }}>
          <option value="">— Vacante (sin asignar) —</option>
          {employees.filter((x) => x.active || x.membershipId === membershipId).map((x) => (
            <option key={x.membershipId} value={x.membershipId}>
              {x.firstName} {x.lastName}{x.floater ? ' · franquero' : x.otherBranch ? ` · ${x.otherBranch}` : ''}
            </option>
          ))}
        </SelectField>
        <Field label={`Fecha (${weekdayShort(workDate)} ${shortDate(workDate)})`} name="workDate" type="date"
               value={workDate} onChange={(e) => setWorkDate(e.target.value)} />
        <SelectField label="Tipo de turno" name="shiftTypeId" value={typeId ?? ''}
                     onChange={(e) => pickType(e.target.value ? Number(e.target.value) : null)}>
          <option value="">Personalizado</option>
          {pickable.map((t) => (
            <option key={t.id} value={t.id}>
              {t.name}{t.dayOff ? '' : ` (${hhmm(t.defaultStart)}–${hhmm(t.defaultEnd)})`}
            </option>
          ))}
        </SelectField>
        <label className={`flex items-center gap-2 text-sm ${vacant ? 'text-slate-400' : ''}`}>
          <input type="checkbox" checked={dayOff} disabled={vacant} onChange={(e) => setDayOff(e.target.checked)} />
          Franco (día libre)
        </label>
        {!dayOff && (
          <div className="grid grid-cols-2 gap-3">
            <Field label="Entrada" name="start" type="time" value={start} onChange={(e) => setStart(e.target.value)} />
            <Field label="Salida" name="end" type="time" value={end} onChange={(e) => setEnd(e.target.value)} />
            {overnight && <p className="col-span-2 text-xs text-indigo-700">Termina al día siguiente (turno nocturno).</p>}
          </div>
        )}
        <div className="space-y-1">
          <label htmlFor="notes" className="block text-sm font-medium text-slate-700">Observaciones</label>
          <textarea id="notes" rows={2} maxLength={500} value={notes} onChange={(e) => setNotes(e.target.value)}
                    className="block w-full rounded-lg border border-slate-300 px-3 py-2 text-sm" />
        </div>
        <div className="flex flex-wrap items-center gap-3">
          <Button type="submit" disabled={busy}>{busy ? 'Guardando…' : 'Guardar'}</Button>
          {onDelete && (
            <button type="button" disabled={busy}
                    onClick={() => { if (confirm('¿Quitar este turno?')) run(onDelete) }}
                    className="text-sm font-medium text-red-600 hover:underline disabled:opacity-50">
              Quitar turno
            </button>
          )}
        </div>
      </form>
    </Modal>
  )
}
