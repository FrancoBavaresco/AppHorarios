import { useState, type FormEvent } from 'react'
import { ApiError } from '../../services/api'
import type { PlanEmployee, Shift, ShiftInput, ShiftType } from '../../types/schedule'
import { hoursLabel, openingAt, type Opening } from '../../utils/openingHours'
import { hhmm, shortDate, timeRange, weekdayShort } from '../../utils/dates'
import { confirmAction } from '../confirm'
import { Alert, Button, Field, Modal, SelectField, STAFF_LABEL } from '../ui'
import ShiftChangeLog from './ShiftChangeLog'
import type { ShiftChange } from './shiftChanges'

interface Props {
  employees: PlanEmployee[]
  /** Personal que rota sin fila todavía (franqueros, refuerzos, a prueba): elegirlo le crea su fila. */
  candidates?: PlanEmployee[]
  shiftTypes: ShiftType[]
  /** Turno a editar, o valores iniciales para uno nuevo. */
  shift?: Shift
  /** membershipId null = vacante */
  initial: { membershipId: number | null; workDate: string }
  published: boolean
  onSave: (input: ShiftInput) => Promise<void>
  onDelete?: () => Promise<void>
  onClose: () => void
  /** Registrar que la persona de este turno faltó o no va a ir. */
  onAbsence?: () => void
  /** Horario de apertura de la sucursal: el turno tiene que entrar ahí. */
  opening?: Opening
  /** Cambios de este turno después de publicar (del más nuevo al más viejo). */
  history?: ShiftChange[]
}

export default function ShiftDialog({ employees, candidates = [], shiftTypes, shift, initial, published, onSave, onDelete, onClose, onAbsence, opening: branchOpening, history = [] }: Props) {
  const usable = shiftTypes.filter((t) => t.active || t.id === shift?.shiftTypeId)
  const [membershipId, setMembershipId] = useState<number | null>(shift ? shift.membershipId : initial.membershipId)
  const vacant = membershipId == null
  // Una fila por persona: quien ya está en la planilla aparece una sola vez; el personal que rota va aparte, con su tipo
  const inGrid = employees.filter((x) => x.active || x.membershipId === membershipId)
  const ids = new Set(inGrid.map((x) => x.membershipId))
  const groups: [string, PlanEmployee[]][] = [
    ['En la planilla', inGrid],
    ['Franqueros, refuerzos y vendedores a prueba', candidates.filter((x) => !ids.has(x.membershipId))],
  ]
  const tagOf = (x: PlanEmployee) => {
    const t = x.staffType && x.staffType !== 'REGULAR' ? STAFF_LABEL[x.staffType] : x.floater ? 'Franquero' : null
    return [t ? ` · ${t}` : '', x.otherBranch ? ` (${x.otherBranch})` : ''].join('')
  }
  const [workDate, setWorkDate] = useState(shift?.workDate ?? initial.workDate)
  const [typeId, setTypeId] = useState<number | null>(shift ? shift.shiftTypeId : usable.find((t) => !t.dayOff)?.id ?? null)
  const pickable = vacant ? usable.filter((t) => !t.dayOff) : usable
  const firstType = usable.find((t) => t.id === typeId)
  const [start, setStart] = useState(shift ? hhmm(shift.startTime) : hhmm(firstType?.defaultStart ?? null))
  const [end, setEnd] = useState(shift ? hhmm(shift.endTime) : hhmm(firstType?.defaultEnd ?? null))
  // Horario cortado: entrada 1 = start, salida 1 = breakStart, entrada 2 = breakEnd, salida 2 = end
  const [split, setSplit] = useState(shift ? !!shift.breakStart : !!firstType?.defaultBreakStart)
  const [breakStart, setBreakStart] = useState(hhmm(shift ? shift.breakStart : firstType?.defaultBreakStart ?? null))
  const [breakEnd, setBreakEnd] = useState(hhmm(shift ? shift.breakEnd : firstType?.defaultBreakEnd ?? null))
  const [dayOff, setDayOff] = useState(shift?.dayOff ?? false)
  const [notes, setNotes] = useState(shift?.notes ?? '')
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  const opening = branchOpening && workDate ? openingAt(branchOpening, workDate) : null
  const overnight = !dayOff && start && end && (split ? [start, breakStart, breakEnd, end].some((t, i, a) => i > 0 && t && a[i - 1] && t <= a[i - 1]) : end <= start)

  /** La observación es de quien tiene el turno: al pasarlo a otra persona se quita, y vuelve si se la elige de nuevo. */
  function pickPerson(id: number | null) {
    setMembershipId(id)
    if (id == null) setDayOff(false)
    const owner = shift?.membershipId
    if (owner == null || !shift?.notes) return
    if (id === owner) { if (!notes) setNotes(shift.notes) } else if (notes === shift.notes) setNotes('')
  }
  const noteRemoved = !!shift?.notes && shift.membershipId != null && membershipId !== shift.membershipId && !notes

  function pickType(id: number | null) {
    setTypeId(id)
    const t = usable.find((x) => x.id === id)
    if (!t) return
    setDayOff(t.dayOff)
    if (!t.dayOff) {
      setStart(hhmm(t.defaultStart))
      setEnd(hhmm(t.defaultEnd))
      setSplit(!!t.defaultBreakStart)
      setBreakStart(hhmm(t.defaultBreakStart))
      setBreakEnd(hhmm(t.defaultBreakEnd))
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
    if (!dayOff && split && (!breakStart || !breakEnd)) return setError('Completá la salida del primer tramo y la entrada del segundo.')
    const cut = !dayOff && split
    run(() => onSave({
      membershipId, workDate, shiftTypeId: typeId, dayOff,
      startTime: dayOff ? null : start, endTime: dayOff ? null : end,
      breakStart: cut ? breakStart : null, breakEnd: cut ? breakEnd : null,
      notes: notes.trim() || null,
    }))
  }

  function toggleSplit(on: boolean) {
    setSplit(on)
    if (on && (!breakStart || !breakEnd) && start && end) {
      // Propuesta: pausa en el medio del horario actual (el encargado la ajusta)
      const [sh, sm] = start.split(':').map(Number), [eh, em] = end.split(':').map(Number)
      const a = sh * 60 + sm, b = (eh * 60 + em <= a ? eh * 60 + em + 1440 : eh * 60 + em)
      const mid = a + Math.round((b - a) / 2 / 30) * 30
      const fmt = (m: number) => `${String(Math.floor((m % 1440) / 60)).padStart(2, '0')}:${String(m % 60).padStart(2, '0')}`
      setBreakStart(fmt(mid - 60))
      setBreakEnd(fmt(mid + 60))
    }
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
                     onChange={(e) => { const v = e.target.value ? Number(e.target.value) : null; pickPerson(v) }}>
          <option value="">— Vacante (sin asignar) —</option>
          {groups.map(([label, list]) => list.length > 0 && (
            <optgroup key={label} label={label}>
              {list.map((x) => (
                <option key={x.membershipId} value={x.membershipId}>
                  {x.firstName} {x.lastName}{tagOf(x)}
                </option>
              ))}
            </optgroup>
          ))}
        </SelectField>
        <Field label={`Fecha (${weekdayShort(workDate)} ${shortDate(workDate)})`} name="workDate" type="date"
               value={workDate} onChange={(e) => setWorkDate(e.target.value)} />
        <SelectField label="Plantilla de horario" name="shiftTypeId" value={typeId ?? ''}
                     onChange={(e) => pickType(e.target.value ? Number(e.target.value) : null)}>
          <option value="">Personalizado</option>
          {pickable.map((t) => (
            <option key={t.id} value={t.id}>
              {t.name}{t.dayOff ? '' : ` (${timeRange({ startTime: t.defaultStart, endTime: t.defaultEnd, breakStart: t.defaultBreakStart, breakEnd: t.defaultBreakEnd })})`}
            </option>
          ))}
        </SelectField>
        <label className={`flex items-center gap-2 text-sm ${vacant ? 'text-slate-400' : ''}`}>
          <input type="checkbox" checked={dayOff} disabled={vacant} onChange={(e) => setDayOff(e.target.checked)} />
          Franco (día libre)
        </label>
        {!dayOff && (
          <label className="flex items-center gap-2 text-sm">
            <input type="checkbox" checked={split} onChange={(e) => toggleSplit(e.target.checked)} />
            Horario cortado (dos tramos, con una pausa en el medio)
          </label>
        )}
        {!dayOff && opening && (
          <p className="text-sm text-slate-600">
            {opening.hours ? `Ese día el local abre ${hoursLabel(opening.hours)}` : 'Ese día el local está cerrado'}{opening.season ? ` (${opening.season})` : ''}.
          </p>
        )}
        {!dayOff && !split && (
          <div className="grid grid-cols-2 gap-3">
            <Field label="Entrada" name="start" type="time" value={start} onChange={(e) => setStart(e.target.value)} />
            <Field label="Salida" name="end" type="time" value={end} onChange={(e) => setEnd(e.target.value)} />
            {overnight && <p className="col-span-2 text-xs text-indigo-700">Termina al día siguiente (turno nocturno).</p>}
          </div>
        )}
        {!dayOff && split && (
          <div className="space-y-3 rounded-lg border border-teal-200 bg-teal-50/40 p-3">
            <p className="text-xs font-semibold uppercase tracking-wide text-teal-800">Primer tramo</p>
            <div className="grid grid-cols-2 gap-3">
              <Field label="Entrada" name="start" type="time" value={start} onChange={(e) => setStart(e.target.value)} />
              <Field label="Salida" name="breakStart" type="time" value={breakStart} onChange={(e) => setBreakStart(e.target.value)} />
            </div>
            <p className="text-xs font-semibold uppercase tracking-wide text-teal-800">Segundo tramo</p>
            <div className="grid grid-cols-2 gap-3">
              <Field label="Entrada" name="breakEnd" type="time" value={breakEnd} onChange={(e) => setBreakEnd(e.target.value)} />
              <Field label="Salida" name="end" type="time" value={end} onChange={(e) => setEnd(e.target.value)} />
            </div>
            {overnight && <p className="text-xs text-indigo-700">Una parte termina al día siguiente.</p>}
            <p className="text-sm text-slate-600">La pausa no cuenta como horas trabajadas.</p>
          </div>
        )}
        <div className="space-y-1">
          <label htmlFor="notes" className="block text-sm font-medium text-slate-700">Observaciones</label>
          <textarea id="notes" rows={2} maxLength={500} value={notes} onChange={(e) => setNotes(e.target.value)}
                    className="block w-full rounded-lg border border-slate-300 px-3 py-2 text-sm" />
          {noteRemoved && <p className="text-sm text-slate-600">Se quitó la observación porque era de {shift?.employeeName}.</p>}
        </div>
        {history.length > 0 && <ShiftChangeLog list={history} />}
        <div className="flex flex-wrap items-center gap-3">
          <Button type="submit" disabled={busy}>{busy ? 'Guardando…' : 'Guardar'}</Button>
          {onDelete && (
            <button type="button" disabled={busy}
                    onClick={async () => { if (await confirmAction({ title: '¿Quitar este turno?', text: published ? 'El calendario está publicado: se avisa a la persona.' : undefined, action: 'Quitar turno' })) run(onDelete) }}
                    className="text-sm font-medium text-red-600 hover:underline disabled:opacity-50">
              Quitar turno
            </button>
          )}
          {onAbsence && <button type="button" disabled={busy} onClick={onAbsence} className="text-sm font-medium link">Faltó o no viene</button>}
        </div>
      </form>
    </Modal>
  )
}
