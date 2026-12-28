import { ABSENCE_KINDS, type AbsenceInput, type AbsenceKind } from '../../types/absence'
import { Field, SelectField } from '../ui'

/** Motivo, días y comentario: los mismos campos para el aviso del empleado y el registro del encargado. */
export default function AbsenceFields({ value, onChange, noShow, min, errors = {} }: {
  value: AbsenceInput; onChange: (v: AbsenceInput) => void; noShow: boolean; min?: string; errors?: Record<string, string>
}) {
  const kinds = (Object.keys(ABSENCE_KINDS) as AbsenceKind[]).filter((k) => noShow || k !== 'NO_SHOW')
  return (
    <>
      <SelectField label="Motivo" name="kind" value={value.kind} onChange={(e) => onChange({ ...value, kind: e.target.value as AbsenceKind })} error={errors.kind}>
        {kinds.map((k) => <option key={k} value={k}>{ABSENCE_KINDS[k]}</option>)}
      </SelectField>
      <div className="grid grid-cols-2 gap-3">
        <Field label="Desde" name="startsOn" type="date" min={min} value={value.startsOn} error={errors.startsOn}
               onChange={(e) => onChange({ ...value, startsOn: e.target.value, endsOn: value.endsOn < e.target.value || value.endsOn === value.startsOn ? e.target.value : value.endsOn })} />
        <Field label="Hasta" name="endsOn" type="date" min={value.startsOn || min} value={value.endsOn} error={errors.endsOn}
               onChange={(e) => onChange({ ...value, endsOn: e.target.value })} />
      </div>
      <Field label="Comentario (opcional)" name="note" value={value.note} maxLength={500} onChange={(e) => onChange({ ...value, note: e.target.value })} error={errors.note} />
    </>
  )
}
