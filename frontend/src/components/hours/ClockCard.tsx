import { useCallback, useEffect, useState } from 'react'
import { ApiError } from '../../services/api'
import { clockApi } from '../../services/hours'
import type { ClockStatus } from '../../types/hours'
import { hhmm, timeRange } from '../../utils/dates'
import { Alert, Button, Card } from '../ui'

const elapsed = (fromIso: string, offsetMs: number) => {
  const min = Math.max(0, Math.floor((Date.now() + offsetMs - new Date(fromIso).getTime()) / 60000))
  return min < 60 ? `${min} min` : `${Math.floor(min / 60)} h ${min % 60} min`
}

/**
 * Fichar entrada y salida queda para una próxima versión: la tarjeta se muestra deshabilitada («Próximamente»).
 * Para activarlo, poner CLOCK_ENABLED en true (el backend ya lo soporta).
 */
const CLOCK_ENABLED = false

/** Fichaje propio: marcar entrada y salida. Se asocia solo al turno publicado que corresponde en ese momento. */
export default function ClockCard() {
  if (!CLOCK_ENABLED) return <ClockSoon />
  return <ClockLive />
}

function ClockSoon() {
  return (
    <Card>
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="min-w-0">
          <h2 className="flex items-center gap-2 font-semibold">
            Fichaje
            <span className="rounded bg-slate-100 px-1.5 py-0.5 text-[11px] font-medium text-slate-600">Próximamente</span>
          </h2>
          <p className="text-sm text-slate-500">Marcar la entrada y la salida desde la app va a estar disponible en una próxima versión.</p>
        </div>
        <button type="button" disabled aria-disabled="true" title="Disponible en una próxima versión"
                className="cursor-not-allowed rounded-lg bg-slate-200 px-4 py-2 text-sm font-semibold text-slate-500">
          Fichar entrada
        </button>
      </div>
    </Card>
  )
}

function ClockLive() {
  const [status, setStatus] = useState<ClockStatus | null>(null)
  const [offset, setOffset] = useState(0) // diferencia entre el reloj del servidor y el del navegador
  const [error, setError] = useState<string | null>(null)
  const [notice, setNotice] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const [, tick] = useState(0)

  const load = useCallback(() => {
    clockApi.status().then((s) => { setStatus(s); setOffset(new Date(s.now).getTime() - Date.now()) }).catch(() => setError('No se pudo cargar el fichaje.'))
  }, [])
  useEffect(() => { load() }, [load])
  useEffect(() => {
    if (!status?.open) return
    const id = setInterval(() => tick((n) => n + 1), 30000)
    return () => clearInterval(id)
  }, [status?.open])

  async function punch(kind: 'in' | 'out') {
    setBusy(true)
    setError(null)
    setNotice(null)
    try {
      const r = kind === 'in' ? await clockApi.clockIn() : await clockApi.clockOut()
      setNotice(kind === 'in' ? `Entrada registrada a las ${hhmm(r.startTime)}.` : `Salida registrada a las ${hhmm(r.endTime)}: ${r.hours} h.`)
      load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'No se pudo conectar con el servidor.')
    } finally {
      setBusy(false)
    }
  }

  const shift = status?.shift
  const open = status?.open
  return (
    <Card>
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="min-w-0">
          <h2 className="font-semibold">Fichaje</h2>
          {!status ? <p className="text-sm text-slate-500">{error ? '' : 'Cargando…'}</p> : open ? (
            <p className="text-sm text-slate-600">
              <span className="mr-1 inline-block h-2 w-2 rounded-full bg-green-500 align-middle" aria-hidden />
              Trabajando desde las <span className="font-semibold tabular-nums">{hhmm(open.startTime)}</span>
              <span className="text-slate-500"> · hace {elapsed(open.createdAt, offset)}</span>
            </p>
          ) : (
            <p className="text-sm text-slate-600">No fichaste la entrada.</p>
          )}
          {status && (shift ? (
            <p className="text-xs text-slate-500">
              Turno {timeRange(shift)}{shift.breakStart && ` · tramo ${shift.segment}`}{shift.branchName && ` · ${shift.branchName}`}
            </p>
          ) : (
            <p className="text-xs text-slate-500">{open ? 'Sin turno asociado: cuenta como horas sin turno.' : 'No tenés un turno ahora: la entrada quedará como horas sin turno.'}</p>
          ))}
        </div>
        {status && (open
          ? <button disabled={busy} onClick={() => punch('out')}
                    className="rounded-lg border border-slate-300 bg-surface px-4 py-2 text-sm font-semibold text-slate-800 shadow-sm hover:bg-slate-50 disabled:opacity-60">
              {busy ? 'Guardando…' : 'Fichar salida'}
            </button>
          : <Button disabled={busy} onClick={() => punch('in')}>{busy ? 'Guardando…' : 'Fichar entrada'}</Button>)}
      </div>
      {error && <div className="mt-3"><Alert>{error}</Alert></div>}
      {notice && <p className="mt-3 rounded-lg bg-green-50 px-3 py-2 text-sm text-green-800" role="status">{notice}</p>}
    </Card>
  )
}
