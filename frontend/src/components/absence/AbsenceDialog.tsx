import { useEffect, useState, type FormEvent } from 'react'
import { absencesApi } from '../../services/absences'
import { ApiError } from '../../services/api'
import { employeesApi } from '../../services/employees'
import type { Absence, AbsenceInput } from '../../types/absence'
import { todayIso } from '../../utils/dates'
import { fullName } from '../../utils/format'
import { Alert, Button, Modal, SelectField } from '../ui'
import AbsenceFields from './AbsenceFields'
import { savingOverVacation } from './overVacation'

/** El encargado registra una falta o licencia, o corrige una ya confirmada. */
export default function AbsenceDialog({ absence, person, day, onDone, onClose }: {
  absence?: Absence
  /** Persona fija (desde la planilla); sin ella se elige de la lista. */
  person?: { id: number; name: string }
  day?: string
  onDone: () => void | Promise<void>
  onClose: () => void
}) {
  const start = day ?? todayIso()
  const [value, setValue] = useState<AbsenceInput>(absence
    ? { kind: absence.kind, startsOn: absence.startsOn, endsOn: absence.endsOn, note: absence.note ?? '' }
    : { kind: 'SICK', startsOn: start, endsOn: start, note: '' })
  const [who, setWho] = useState<number | ''>(person?.id ?? '')
  const [people, setPeople] = useState<{ id: number; name: string }[]>([])
  const [freeShifts, setFreeShifts] = useState(true)
  const [errors, setErrors] = useState<Record<string, string>>({})
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const fixed = absence?.employeeName ?? person?.name

  useEffect(() => {
    if (fixed) return
    employeesApi.list().then((l) => setPeople(l.filter((e) => e.role === 'EMPLOYEE' && e.status !== 'INACTIVE').map((e) => ({ id: e.id, name: fullName(e) }))
      .sort((a, b) => a.name.localeCompare(b.name)))).catch(() => setError('No se pudo cargar el personal.'))
  }, [fixed])

  async function submit(e: FormEvent) {
    e.preventDefault()
    setError(null)
    setErrors({})
    if (!absence && who === '') return setError('Elegí a la persona.')
    if (!value.startsOn || !value.endsOn) return setError('Indicá desde y hasta qué día.')
    setBusy(true)
    try {
      const saved = await savingOverVacation((over) => absence
        ? absencesApi.update(absence.id, value, freeShifts, over) : absencesApi.record(who as number, value, freeShifts, over))
      if (!saved) return
      await onDone()
      onClose()
    } catch (err) {
      if (err instanceof ApiError) setErrors(err.fieldErrors)
      setError(err instanceof ApiError ? err.message : 'No se pudo conectar con el servidor.')
    } finally {
      setBusy(false)
    }
  }

  return (
    <Modal title={absence ? 'Corregir ausencia' : 'Registrar falta o licencia'} onClose={onClose}>
      <form onSubmit={submit} className="space-y-4" noValidate>
        {error && <Alert>{error}</Alert>}
        {fixed ? <p className="font-semibold">{fixed}</p> : (
          <SelectField label="Empleado" name="membershipId" value={who} onChange={(e) => setWho(e.target.value ? Number(e.target.value) : '')}>
            <option value="">Elegí…</option>
            {people.map((p) => <option key={p.id} value={p.id}>{p.name}</option>)}
          </SelectField>
        )}
        <AbsenceFields value={value} onChange={setValue} noShow errors={errors} />
        {value.endsOn >= todayIso() && (
          <label className="flex items-start gap-2 text-sm max-sm:min-h-11">
            <input type="checkbox" className="mt-0.5 h-4 w-4 shrink-0" checked={freeShifts} onChange={(e) => setFreeShifts(e.target.checked)} />
            <span>Dejar vacantes sus turnos de esos días, para que los cubra otro
              <span className="block text-slate-600">Los que ya empezaron no cambian: en Horas figuran como ausencia.</span></span>
          </label>
        )}
        <p className="text-sm text-slate-600">Se le avisa a la persona. El motivo no lo ven sus compañeros.</p>
        <div className="flex justify-end gap-2">
          <button type="button" onClick={onClose} className="rounded-lg px-4 py-2 text-sm font-medium text-slate-600 hover:bg-slate-100 max-sm:min-h-11">Cancelar</button>
          <Button type="submit" disabled={busy}>{busy ? 'Guardando…' : absence ? 'Guardar cambios' : 'Registrar'}</Button>
        </div>
      </form>
    </Modal>
  )
}
