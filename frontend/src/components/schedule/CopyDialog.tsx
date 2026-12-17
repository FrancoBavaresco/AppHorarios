import { useState, type FormEvent } from 'react'
import { ApiError } from '../../services/api'
import type { Branch } from '../../types/branch'
import type { CopyResult } from '../../types/schedule'
import { addDays, daysOfMonth, mondayOf, pad } from '../../utils/dates'
import { Alert, Button, Field, Modal, SelectField } from '../ui'

type Mode = 'week' | 'day' | 'month'

interface Props {
  defaultDate: string
  /** Mes del calendario de destino. */
  year: number
  month: number
  branchId: number
  branches: Branch[]
  onCopy: (sourceFrom: string, sourceTo: string, targetFrom: string, sourceBranchId: number) => Promise<CopyResult>
  onClose: () => void
}

const modeLabels: Record<Mode, string> = { week: 'Una semana', day: 'Un día', month: 'Mes completo' }

/** Copia un día, una semana o un mes, de esta sucursal o de otra (desde otra sucursal llegan como vacantes). */
export default function CopyDialog({ defaultDate, year, month, branchId, branches, onCopy, onClose }: Props) {
  const [mode, setMode] = useState<Mode>('week')
  const [sourceBranch, setSourceBranch] = useState(branchId)
  const [source, setSource] = useState(mondayOf(defaultDate))
  const [target, setTarget] = useState(addDays(mondayOf(defaultDate), 7))
  const [sourceMonth, setSourceMonth] = useState(`${year}-${pad(month)}`)
  const [result, setResult] = useState<CopyResult | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  const otherBranch = sourceBranch !== branchId
  const monthDays = daysOfMonth(Number(sourceMonth.slice(0, 4)), Number(sourceMonth.slice(5, 7)))
  const from = mode === 'week' ? mondayOf(source) : mode === 'month' ? monthDays[0] : source
  const to = mode === 'week' ? addDays(from, 6) : mode === 'month' ? monthDays[monthDays.length - 1] : from
  const targetFrom = mode === 'week' ? mondayOf(target) : mode === 'month' ? `${year}-${pad(month)}-01` : target
  const same = from === targetFrom && !otherBranch

  async function submit(e: FormEvent) {
    e.preventDefault()
    setBusy(true)
    setError(null)
    try {
      setResult(await onCopy(from, to, targetFrom, sourceBranch))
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
          <p><span className="font-semibold">{result.created}</span> {otherBranch ? 'turnos vacantes creados' : 'turnos copiados'}
            {result.skipped > 0 && <>, <span className="font-semibold">{result.skipped}</span> omitidos</>}.</p>
          {otherBranch && result.created > 0 && <p className="text-slate-600">Asignalos desde la fila «Vacantes» de la grilla.</p>}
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
          {branches.length > 1 && (
            <SelectField label="Sucursal de origen" name="sourceBranch" value={sourceBranch}
                         onChange={(e) => setSourceBranch(Number(e.target.value))}>
              {branches.map((b) => <option key={b.id} value={b.id}>{b.name}{b.id === branchId ? ' (esta)' : ''}</option>)}
            </SelectField>
          )}
          <div className="flex flex-wrap gap-2" role="radiogroup" aria-label="Qué copiar">
            {(['week', 'day', 'month'] as const).map((m) => (
              <button key={m} type="button" role="radio" aria-checked={mode === m} onClick={() => setMode(m)}
                      className={`rounded-lg border px-3 py-1.5 text-sm ${mode === m ? 'border-indigo-500 bg-indigo-50 text-indigo-700' : 'border-slate-300'}`}>
                {modeLabels[m]}
              </button>
            ))}
          </div>
          {mode === 'month' ? (
            <Field label="Mes de origen" name="sourceMonth" type="month" value={sourceMonth} onChange={(e) => setSourceMonth(e.target.value)} />
          ) : (
            <>
              <Field label={mode === 'week' ? 'Semana de origen (cualquier día)' : 'Día de origen'} name="source" type="date"
                     value={source} onChange={(e) => setSource(e.target.value)} />
              <Field label={mode === 'week' ? 'Semana de destino (cualquier día)' : 'Día de destino'} name="target" type="date"
                     value={target} onChange={(e) => setTarget(e.target.value)} />
            </>
          )}
          <p className="text-xs text-slate-500">
            {mode === 'week' && `Del lunes ${from} al domingo ${to} → semana del ${targetFrom}.`}
            {mode === 'day' && `${from} → ${targetFrom}.`}
            {mode === 'month' && `Del ${from} al ${to} → mismo número de día en este mes.`}
            {' '}Se omiten los turnos que choquen con los existentes y los días fuera de este mes.
          </p>
          {otherBranch && (
            <p className="rounded-lg bg-sky-50 px-3 py-2 text-xs text-sky-800">
              Desde otra sucursal se copian los horarios como <strong>turnos vacantes</strong> (sin empleado) para que
              los asignes a tu personal. Los francos no se copian.
            </p>
          )}
          <Button type="submit" disabled={busy || same}>{busy ? 'Copiando…' : 'Copiar'}</Button>
        </form>
      )}
    </Modal>
  )
}
