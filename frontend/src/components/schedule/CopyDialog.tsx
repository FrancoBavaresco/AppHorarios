import { useState, type FormEvent } from 'react'
import { ApiError } from '../../services/api'
import type { CopyResult } from '../../types/schedule'
import { addDays, mondayOf } from '../../utils/dates'
import { Alert, Button, Field, Modal } from '../ui'

interface Props {
  defaultDate: string
  onCopy: (sourceFrom: string, sourceTo: string, targetFrom: string) => Promise<CopyResult>
  onClose: () => void
}

/** Copia un día o una semana completa a otra fecha del calendario. */
export default function CopyDialog({ defaultDate, onCopy, onClose }: Props) {
  const [mode, setMode] = useState<'day' | 'week'>('week')
  const [source, setSource] = useState(mondayOf(defaultDate))
  const [target, setTarget] = useState(addDays(mondayOf(defaultDate), 7))
  const [result, setResult] = useState<CopyResult | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  const from = mode === 'week' ? mondayOf(source) : source
  const to = mode === 'week' ? addDays(from, 6) : from
  const targetFrom = mode === 'week' ? mondayOf(target) : target

  async function submit(e: FormEvent) {
    e.preventDefault()
    setBusy(true)
    setError(null)
    try {
      setResult(await onCopy(from, to, targetFrom))
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'No se pudo conectar con el servidor.')
    } finally {
      setBusy(false)
    }
  }

  return (
    <Modal title="Copiar horarios" onClose={onClose}>
      {result ? (
        <div className="space-y-3 text-sm">
          <p><span className="font-semibold">{result.created}</span> turnos copiados
            {result.skipped > 0 && <>, <span className="font-semibold">{result.skipped}</span> omitidos</>}.</p>
          {result.skippedReasons.length > 0 && (
            <ul className="max-h-40 list-disc space-y-1 overflow-y-auto pl-5 text-slate-600">
              {result.skippedReasons.map((r, i) => <li key={i}>{r}</li>)}
            </ul>
          )}
          <Button onClick={onClose}>Listo</Button>
        </div>
      ) : (
        <form onSubmit={submit} className="space-y-4">
          {error && <Alert>{error}</Alert>}
          <div className="flex gap-2" role="radiogroup" aria-label="Qué copiar">
            {(['week', 'day'] as const).map((m) => (
              <button key={m} type="button" role="radio" aria-checked={mode === m} onClick={() => setMode(m)}
                      className={`rounded-lg border px-3 py-1.5 text-sm ${mode === m ? 'border-indigo-500 bg-indigo-50 text-indigo-700' : 'border-slate-300'}`}>
                {m === 'week' ? 'Una semana' : 'Un día'}
              </button>
            ))}
          </div>
          <Field label={mode === 'week' ? 'Semana de origen (cualquier día)' : 'Día de origen'} name="source" type="date"
                 value={source} onChange={(e) => setSource(e.target.value)} />
          <Field label={mode === 'week' ? 'Semana de destino (cualquier día)' : 'Día de destino'} name="target" type="date"
                 value={target} onChange={(e) => setTarget(e.target.value)} />
          <p className="text-xs text-slate-500">
            {mode === 'week' ? `Del lunes ${from} al domingo ${to} → semana del ${targetFrom}.` : `${from} → ${targetFrom}.`}
            {' '}Se omiten los turnos que choquen con los existentes y los días fuera de este mes.
          </p>
          <Button type="submit" disabled={busy || from === targetFrom}>{busy ? 'Copiando…' : 'Copiar'}</Button>
        </form>
      )}
    </Modal>
  )
}
