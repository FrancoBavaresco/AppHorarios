import { useEffect, useState, type FormEvent } from 'react'
import { ApiError } from '../../services/api'
import { shiftTypesApi, type ShiftTypeInput } from '../../services/schedules'
import type { ShiftType } from '../../types/schedule'
import { hhmm } from '../../utils/dates'
import { Alert, Button, Card, Field, Modal } from '../ui'

const empty: ShiftTypeInput = { name: '', color: '#3b82f6', defaultStart: '09:00', defaultEnd: '17:00', dayOff: false }

/** RF-03: tipos de turno de la empresa. Desactivar un tipo no altera los turnos ya asignados. */
export default function ShiftTypesCard() {
  const [types, setTypes] = useState<ShiftType[] | null>(null)
  const [editing, setEditing] = useState<{ id?: number; input: ShiftTypeInput } | null>(null)
  const [error, setError] = useState<string | null>(null)

  const load = () => shiftTypesApi.list().then(setTypes).catch(() => setError('No se pudieron cargar los tipos de turno.'))
  useEffect(() => { load() }, [])

  async function toggle(t: ShiftType) {
    try {
      await shiftTypesApi.update(t.id, { name: t.name, color: t.color, defaultStart: hhmm(t.defaultStart) || null,
        defaultEnd: hhmm(t.defaultEnd) || null, dayOff: t.dayOff, active: !t.active })
      await load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Error de conexión.')
    }
  }

  return (
    <Card>
      <div className="mb-3 flex items-center justify-between">
        <h2 className="font-semibold">Tipos de turno</h2>
        <button className="text-sm font-medium text-indigo-600 hover:underline" onClick={() => setEditing({ input: empty })}>Nuevo tipo</button>
      </div>
      {error && <Alert>{error}</Alert>}
      {!types ? <p className="text-sm text-slate-500">Cargando…</p> : (
        <ul className="divide-y divide-slate-100 text-sm">
          {types.map((t) => (
            <li key={t.id} className={`flex flex-wrap items-center gap-3 py-2 ${t.active ? '' : 'opacity-50'}`}>
              <span className="h-4 w-4 rounded" style={{ backgroundColor: t.color }} />
              <span className="font-medium">{t.name}</span>
              <span className="text-slate-500">{t.dayOff ? 'Franco' : `${hhmm(t.defaultStart) || '—'} – ${hhmm(t.defaultEnd) || '—'}`}</span>
              <span className="ml-auto flex gap-3">
                <button className="text-indigo-600 hover:underline" onClick={() => setEditing({
                  id: t.id, input: { name: t.name, color: t.color, defaultStart: hhmm(t.defaultStart) || null, defaultEnd: hhmm(t.defaultEnd) || null, dayOff: t.dayOff, active: t.active },
                })}>Editar</button>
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

function ShiftTypeDialog({ initial, id, onClose, onSaved }: { initial: ShiftTypeInput; id?: number; onClose: () => void; onSaved: () => void }) {
  const [input, setInput] = useState(initial)
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  async function submit(e: FormEvent) {
    e.preventDefault()
    if (!input.name.trim()) return setError('Ingresá un nombre.')
    setBusy(true)
    setError(null)
    try {
      const body = { ...input, defaultStart: input.dayOff ? null : input.defaultStart || null, defaultEnd: input.dayOff ? null : input.defaultEnd || null }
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
    <Modal title={id ? 'Editar tipo de turno' : 'Nuevo tipo de turno'} onClose={onClose}>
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
          <div className="grid grid-cols-2 gap-3">
            <Field label="Entrada sugerida" name="defaultStart" type="time" value={input.defaultStart ?? ''} onChange={(e) => setInput({ ...input, defaultStart: e.target.value })} />
            <Field label="Salida sugerida" name="defaultEnd" type="time" value={input.defaultEnd ?? ''} onChange={(e) => setInput({ ...input, defaultEnd: e.target.value })} />
          </div>
        )}
        <p className="text-xs text-slate-500">Cambiar un tipo no modifica los turnos ya asignados.</p>
        <Button type="submit" disabled={busy}>{busy ? 'Guardando…' : 'Guardar'}</Button>
      </form>
    </Modal>
  )
}
