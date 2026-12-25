import { useEffect, useState, type FormEvent } from 'react'
import { ApiError } from '../../services/api'
import { shiftTypesApi, type ShiftTypeInput } from '../../services/schedules'
import type { ShiftType } from '../../types/schedule'
import { hhmm, timeRange } from '../../utils/dates'
import { templateHours } from './gridEditing'
import { Alert, Button, Card, Field, Modal } from '../ui'

const empty: ShiftTypeInput = { name: '', color: '#3b82f6', defaultStart: '09:00', defaultEnd: '17:00', dayOff: false }

/** RF-03: plantillas de horario (tipos de turno) de la empresa. Desactivar una no altera los turnos ya asignados. */
export default function ShiftTypesCard() {
  const [types, setTypes] = useState<ShiftType[] | null>(null)
  const [editing, setEditing] = useState<{ id?: number; input: ShiftTypeInput } | null>(null)
  const [error, setError] = useState<string | null>(null)

  const load = () => shiftTypesApi.list().then(setTypes).catch(() => setError('No se pudieron cargar las plantillas.'))
  useEffect(() => { load() }, [])

  async function toggle(t: ShiftType) {
    try {
      await shiftTypesApi.update(t.id, { ...inputOf(t), active: !t.active })
      await load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Error de conexión.')
    }
  }

  return (
    <Card>
      <div className="mb-3 flex items-center justify-between">
        <h2 className="font-semibold">Plantillas de horario</h2>
        <Button onClick={() => setEditing({ input: empty })}>Nueva plantilla</Button>
      </div>
      {error && <Alert>{error}</Alert>}
      {!types ? <p className="text-sm text-slate-500">Cargando…</p> : (
        <ul className="divide-y divide-slate-100 text-sm">
          {types.map((t) => (
            <li key={t.id} className={`flex flex-wrap items-center gap-3 py-2 ${t.active ? '' : 'opacity-50'}`}>
              {t.active && types.filter((x) => x.active).indexOf(t) < 9
                ? <kbd title="Tecla para asignarla en la grilla" className="w-5 rounded bg-slate-100 text-center font-mono text-[11px] text-slate-500">{types.filter((x) => x.active).indexOf(t) + 1}</kbd>
                : <span className="w-5" />}
              <span className="h-4 w-4 rounded" style={{ backgroundColor: t.color }} />
              <span className="font-medium">{t.name}</span>
              <span className="text-slate-500">{t.dayOff ? 'Franco' : t.defaultStart ? timeRange({ startTime: t.defaultStart, endTime: t.defaultEnd, breakStart: t.defaultBreakStart, breakEnd: t.defaultBreakEnd }) : '—'}</span>
              {templateHours(t) !== null && <span className="text-slate-400">{templateHours(t)} h</span>}
              {t.defaultBreakStart && <span className="rounded bg-teal-50 px-1.5 py-0.5 text-[11px] font-medium text-teal-700 ring-1 ring-teal-200">cortado</span>}
              <span className="ml-auto flex gap-3">
                <button className="text-indigo-600 hover:underline" onClick={() => setEditing({
                  id: t.id, input: inputOf(t),
                })}>Editar</button>
                <button className="text-indigo-600 hover:underline" onClick={() => setEditing({ input: { ...inputOf(t), name: `${t.name} (copia)`, active: true } })}>Duplicar</button>
                <button className="text-slate-500 hover:underline" onClick={() => toggle(t)}>{t.active ? 'Desactivar' : 'Activar'}</button>
              </span>
            </li>
          ))}
        </ul>
      )}
      {editing && <ShiftTypeDialog initial={editing.input} id={editing.id} onClose={() => setEditing(null)} onSaved={load} />}
    </Card>
  )
}

const inputOf = (t: ShiftType): ShiftTypeInput => ({
  name: t.name, color: t.color, defaultStart: hhmm(t.defaultStart) || null, defaultEnd: hhmm(t.defaultEnd) || null,
  defaultBreakStart: hhmm(t.defaultBreakStart) || null, defaultBreakEnd: hhmm(t.defaultBreakEnd) || null, dayOff: t.dayOff, active: t.active,
})

function ShiftTypeDialog({ initial, id, onClose, onSaved }: { initial: ShiftTypeInput; id?: number; onClose: () => void; onSaved: () => void }) {
  const [input, setInput] = useState(initial)
  const [split, setSplit] = useState(!!initial.defaultBreakStart)
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  async function submit(e: FormEvent) {
    e.preventDefault()
    if (!input.name.trim()) return setError('Ingresá un nombre.')
    setBusy(true)
    setError(null)
    try {
      const cut = !input.dayOff && split
      const body = { ...input, defaultStart: input.dayOff ? null : input.defaultStart || null, defaultEnd: input.dayOff ? null : input.defaultEnd || null,
        defaultBreakStart: cut ? input.defaultBreakStart || null : null, defaultBreakEnd: cut ? input.defaultBreakEnd || null : null }
      if (id) await shiftTypesApi.update(id, body)
      else await shiftTypesApi.create(body)
      onSaved()
      onClose()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Error de conexión.')
      setBusy(false)
    }
  }

  return (
    <Modal title={id ? 'Editar plantilla' : 'Nueva plantilla'} onClose={onClose}>
      <form onSubmit={submit} className="space-y-4" noValidate>
        {error && <Alert>{error}</Alert>}
        <Field label="Nombre" name="name" value={input.name} maxLength={60} onChange={(e) => setInput({ ...input, name: e.target.value })} />
        <div className="flex items-center gap-3">
          <label htmlFor="color" className="text-sm font-medium text-slate-700">Color</label>
          <input id="color" type="color" value={input.color} onChange={(e) => setInput({ ...input, color: e.target.value })} className="h-9 w-14 rounded border border-slate-300" />
        </div>
        <label className="flex items-center gap-2 text-sm">
          <input type="checkbox" checked={input.dayOff} onChange={(e) => setInput({ ...input, dayOff: e.target.checked })} />
          Es un franco (sin horario)
        </label>
        {!input.dayOff && (
          <label className="flex items-center gap-2 text-sm">
            <input type="checkbox" checked={split} onChange={(e) => setSplit(e.target.checked)} />
            Horario cortado (dos tramos)
          </label>
        )}
        {!input.dayOff && (
          <div className="grid grid-cols-2 gap-3">
            <Field label={split ? 'Entrada 1.er tramo' : 'Entrada sugerida'} name="defaultStart" type="time" value={input.defaultStart ?? ''} onChange={(e) => setInput({ ...input, defaultStart: e.target.value })} />
            {split && <Field label="Salida 1.er tramo" name="defaultBreakStart" type="time" value={input.defaultBreakStart ?? ''} onChange={(e) => setInput({ ...input, defaultBreakStart: e.target.value })} />}
            {split && <Field label="Entrada 2.º tramo" name="defaultBreakEnd" type="time" value={input.defaultBreakEnd ?? ''} onChange={(e) => setInput({ ...input, defaultBreakEnd: e.target.value })} />}
            <Field label={split ? 'Salida 2.º tramo' : 'Salida sugerida'} name="defaultEnd" type="time" value={input.defaultEnd ?? ''} onChange={(e) => setInput({ ...input, defaultEnd: e.target.value })} />
          </div>
        )}
        <p className="text-sm text-slate-600">Cambiar una plantilla no modifica los turnos ya asignados.</p>
        <Button type="submit" disabled={busy}>{busy ? 'Guardando…' : 'Guardar'}</Button>
      </form>
    </Modal>
  )
}
