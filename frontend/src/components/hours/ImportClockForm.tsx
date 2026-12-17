import { useState, type FormEvent } from 'react'
import { ApiError } from '../../services/api'
import { workRecordsApi } from '../../services/hours'
import type { ImportResult } from '../../types/hours'
import { Alert, Button, Modal } from '../ui'

const EXAMPLE = 'email;fecha;entrada;salida;nota\nana@empresa.com;2026-12-01;06:02;14:00;\nbeto@empresa.com;01/12/2026;14:10;22:05;Reemplazo'

/** Importa un CSV de fichajes (de un reloj o una planilla) y muestra qué filas se omitieron. */
export default function ImportClockForm({ onDone, onClose }: { onDone: () => void; onClose: () => void }) {
  const [file, setFile] = useState<File | null>(null)
  const [result, setResult] = useState<ImportResult | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  async function submit(e: FormEvent) {
    e.preventDefault()
    if (!file) return
    if (file.size > 1_000_000) { setError('El archivo supera 1 MB: dividilo en partes.'); return }
    setBusy(true)
    setError(null)
    try {
      const r = await workRecordsApi.importCsv(await file.text())
      setResult(r)
      if (r.created > 0) onDone()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'No se pudo conectar con el servidor.')
    } finally {
      setBusy(false)
    }
  }

  return (
    <Modal title="Importar fichajes" onClose={onClose} wide>
      <form onSubmit={submit} className="space-y-4 text-sm" noValidate>
        {error && <Alert>{error}</Alert>}
        <p className="text-slate-600">
          Archivo CSV (separado por coma o punto y coma) con el encabezado <code className="rounded bg-slate-100 px-1">email, fecha, entrada, salida</code> y
          opcionalmente <code className="rounded bg-slate-100 px-1">nota</code>. Cada fila se asocia al turno publicado de esa persona ese día; si no tiene, queda
          como horas sin turno. Las filas que choquen con horas ya registradas se omiten, así que reimportar el mismo archivo no duplica nada.
        </p>
        <pre className="overflow-x-auto rounded-lg bg-slate-50 p-3 text-xs text-slate-600">{EXAMPLE}</pre>
        <input type="file" accept=".csv,text/csv,text/plain" aria-label="Archivo CSV"
               onChange={(e) => { setFile(e.target.files?.[0] ?? null); setResult(null) }}
               className="block w-full text-sm file:mr-3 file:rounded-lg file:border-0 file:bg-indigo-50 file:px-3 file:py-2 file:font-medium file:text-indigo-700" />
        <Button type="submit" disabled={busy || !file}>{busy ? 'Importando…' : 'Importar'}</Button>

        {result && (
          <div className="space-y-2" role="status">
            <p className={result.created ? 'text-green-800' : 'text-slate-600'}>
              {result.created} registro(s) importados, {result.linked} asociados a un turno
              {result.errors.length > 0 && `; ${result.errors.length} fila(s) omitidas`}.
            </p>
            {result.errors.length > 0 && (
              <ul className="max-h-48 divide-y divide-slate-100 overflow-y-auto rounded-lg border border-slate-200">
                {result.errors.map((e) => (
                  <li key={e.line} className="px-3 py-1.5"><span className="font-medium tabular-nums">Línea {e.line}:</span> {e.message}</li>
                ))}
              </ul>
            )}
          </div>
        )}
      </form>
    </Modal>
  )
}
