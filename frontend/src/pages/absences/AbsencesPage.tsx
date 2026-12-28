import { useCallback, useEffect, useState, type FormEvent } from 'react'
import { useSearchParams } from 'react-router-dom'
import AbsenceDialog from '../../components/absence/AbsenceDialog'
import AbsenceFields from '../../components/absence/AbsenceFields'
import AbsenceItem from '../../components/absence/AbsenceItem'
import { Alert, Button, Card, Notice } from '../../components/ui'
import { useAuth } from '../../hooks/useAuth'
import { absencesApi } from '../../services/absences'
import { ApiError } from '../../services/api'
import { branchesApi } from '../../services/branches'
import type { Absence, AbsenceInput, AbsenceStatus } from '../../types/absence'
import { manages } from '../../types/auth'
import { todayIso } from '../../utils/dates'

/** Faltas y licencias. Empleado: avisar que no va y ver sus avisos. Encargado y dueño: confirmar, registrar y corregir. */
export default function AbsencesPage() {
  const { me } = useAuth()
  return manages(me?.role) ? <ManagerAbsences /> : <EmployeeAbsences />
}

const LOAD_ERROR = 'No se pudieron cargar las ausencias.'
const PAGE = 30

function EmployeeAbsences() {
  const today = todayIso()
  // Desde un turno se llega con el día elegido (?day=)
  const asked = useSearchParams()[0].get('day')
  const start = asked && /^\d{4}-\d{2}-\d{2}$/.test(asked) && asked >= today ? asked : today
  const [value, setValue] = useState<AbsenceInput>({ kind: 'SICK', startsOn: start, endsOn: start, note: '' })
  const [mine, setMine] = useState<Absence[] | null>(null)
  const [message, setMessage] = useState<{ ok: boolean; text: string } | null>(null)
  const [errors, setErrors] = useState<Record<string, string>>({})
  const [loadError, setLoadError] = useState(false)
  const [busy, setBusy] = useState(false)

  const load = useCallback(() => { absencesApi.mine().then((l) => { setMine(l); setLoadError(false) }).catch(() => setLoadError(true)) }, [])
  useEffect(() => { load() }, [load])

  async function submit(e: FormEvent) {
    e.preventDefault()
    setMessage(null)
    setErrors({})
    if (!value.startsOn || !value.endsOn) return setMessage({ ok: false, text: 'Indicá desde y hasta qué día.' })
    setBusy(true)
    try {
      await absencesApi.report(value)
      setMessage({ ok: true, text: 'Aviso enviado. Hasta que tu encargado lo confirme, tus turnos siguen a tu nombre.' })
      setValue({ ...value, note: '' })
      load()
    } catch (err) {
      if (err instanceof ApiError) setErrors(err.fieldErrors)
      setMessage({ ok: false, text: err instanceof ApiError ? err.message : 'No se pudo conectar con el servidor.' })
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="max-w-2xl space-y-4">
      <h1 className="text-2xl font-bold">Ausencias</h1>
      <Card>
        <form onSubmit={submit} className="space-y-4" noValidate>
          <div>
            <h2 className="text-lg font-semibold">Avisar que no voy</h2>
            <p className="text-sm text-slate-600">Le llega a tu encargado. Tus compañeros no ven el motivo.</p>
          </div>
          {message && <Notice ok={message.ok}>{message.text}</Notice>}
          <AbsenceFields value={value} onChange={setValue} noShow={false} min={today} errors={errors} />
          <p className="text-sm text-slate-600">Si es urgente, además llamá a tu encargado.</p>
          <Button type="submit" disabled={busy}>{busy ? 'Enviando…' : 'Enviar aviso'}</Button>
        </form>
      </Card>
      <section className="space-y-2">
        <h2 className="text-lg font-semibold">Mis ausencias</h2>
        {loadError ? <Alert>{LOAD_ERROR}</Alert> : !mine ? <p className="text-slate-500">Cargando…</p>
          : mine.length === 0 ? <p className="text-sm text-slate-600">No tenés ausencias registradas.</p>
            : <ul className="space-y-2">{mine.map((a) => <AbsenceItem key={a.id} a={a} manager={false} onChange={load} />)}</ul>}
      </section>
    </div>
  )
}

function ManagerAbsences() {
  const [list, setList] = useState<Absence[] | null>(null)
  const [branches, setBranches] = useState<{ id: number; name: string }[]>([])
  const [branchId, setBranchId] = useState<number | ''>('')
  const [status, setStatus] = useState<AbsenceStatus | ''>('')
  const [adding, setAdding] = useState(false)
  const [error, setError] = useState(false)
  const [visible, setVisible] = useState(PAGE)

  const load = useCallback(() => {
    return absencesApi.search({ branchId: branchId || undefined }).then((l) => { setList(l); setError(false) }).catch(() => setError(true))
  }, [branchId])
  useEffect(() => { load() }, [load])
  useEffect(() => { branchesApi.list().then((l) => setBranches(l.filter((b) => b.active))).catch(() => {}) }, [])

  const selectCls = 'rounded-lg border border-slate-300 bg-surface px-3 py-2 text-sm max-sm:min-h-11'
  const reported = (list ?? []).filter((a) => a.status === 'REPORTED')
  const others = (list ?? []).filter((a) => a.status !== 'REPORTED' && (!status || a.status === status))
  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h1 className="text-2xl font-bold">Ausencias</h1>
        <Button type="button" onClick={() => setAdding(true)}>Registrar falta o licencia</Button>
      </div>
      {branches.length > 1 && (
        <select aria-label="Sucursal" value={branchId} onChange={(e) => { setBranchId(e.target.value ? Number(e.target.value) : ''); setVisible(PAGE) }} className={selectCls}>
          <option value="">Todas las sucursales</option>
          {branches.map((b) => <option key={b.id} value={b.id}>{b.name}</option>)}
        </select>
      )}
      {error && <Alert>{LOAD_ERROR}</Alert>}
      {!list ? !error && <p className="text-slate-500">Cargando…</p> : (
        <>
          <section className="space-y-2">
            <h2 className="text-lg font-semibold">Avisos sin confirmar ({reported.length})</h2>
            {reported.length === 0 ? <p className="text-sm text-slate-600">Nadie avisó que va a faltar.</p>
              : <ul className="space-y-2">{reported.map((a) => <AbsenceItem key={a.id} a={a} manager onChange={load} />)}</ul>}
          </section>
          <section className="space-y-2">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <h2 className="text-lg font-semibold">Registro</h2>
              <select aria-label="Estado" value={status} onChange={(e) => { setStatus(e.target.value as AbsenceStatus | ''); setVisible(PAGE) }} className={selectCls}>
                <option value="">Todos los estados</option>
                <option value="CONFIRMED">Confirmadas</option>
                <option value="REJECTED">No aceptadas</option>
                <option value="CANCELLED">Anuladas</option>
              </select>
            </div>
            {others.length === 0 ? <p className="text-sm text-slate-600">No hay faltas ni licencias registradas.</p>
              : <ul className="space-y-2">{others.slice(0, visible).map((a) => <AbsenceItem key={a.id} a={a} manager onChange={load} />)}</ul>}
            {others.length > visible && <button type="button" className="text-sm font-medium link" onClick={() => setVisible(visible + PAGE)}>Mostrar más ({others.length - visible} restantes)</button>}
          </section>
        </>
      )}
      {adding && <AbsenceDialog onDone={load} onClose={() => setAdding(false)} />}
    </div>
  )
}
