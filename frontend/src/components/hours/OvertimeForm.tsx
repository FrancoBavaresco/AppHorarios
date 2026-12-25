import { useState, type FormEvent } from 'react'
import { ApiError } from '../../services/api'
import { overtimeApi } from '../../services/hours'
import { todayIso } from '../../utils/dates'
import { Alert, Button, Field, Modal, SelectField } from '../ui'

interface Props {
  /** request: el propio empleado pide; record: el encargado carga para alguien (queda aprobada). */
  mode: 'request' | 'record'
  employees?: { id: number; name: string }[]
  branches?: { id: number; name: string }[]
  onDone: () => void
  onClose: () => void
}

/** RF-07: fecha, horario y motivo opcional. Si la hora de fin es menor, termina al día siguiente. */
export default function OvertimeForm({ mode, employees = [], branches = [], onDone, onClose }: Props) {
  const [membershipId, setMembershipId] = useState<number | ''>('')
  const [branchId, setBranchId] = useState<number | ''>('')
  const [workDate, setWorkDate] = useState(todayIso())
  const [startTime, setStartTime] = useState('')
  const [endTime, setEndTime] = useState('')
  const [reason, setReason] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  const overnight = startTime && endTime && endTime <= startTime
  const hours = startTime && endTime ? (() => {
    const [sh, sm] = startTime.split(':').map(Number)
    const [eh, em] = endTime.split(':').map(Number)
    let mins = eh * 60 + em - (sh * 60 + sm)
    if (mins <= 0) mins += 24 * 60
    return Math.round(mins / 6) / 10
  })() : null

  async function submit(e: FormEvent) {
    e.preventDefault()
    if (mode === 'record' && membershipId === '') { setError('Elegí el empleado.'); return }
    setBusy(true)
    setError(null)
    try {
      const input = { workDate, startTime, endTime, reason: reason.trim(), membershipId: membershipId || undefined, branchId: branchId || undefined }
      await (mode === 'record' ? overtimeApi.record(input) : overtimeApi.request(input))
      onDone()
      onClose()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'No se pudo conectar con el servidor.')
    } finally {
      setBusy(false)
    }
  }

  return (
    <Modal title={mode === 'record' ? 'Cargar horas extras' : 'Pedir horas extras'} onClose={onClose}>
      <form onSubmit={submit} className="space-y-4 text-sm" noValidate>
        {error && <Alert>{error}</Alert>}
        {mode === 'record' && (
          <SelectField label="Empleado" name="membershipId" value={membershipId} required
                       onChange={(e) => setMembershipId(e.target.value ? Number(e.target.value) : '')}>
            <option value="">Elegí…</option>
            {employees.map((x) => <option key={x.id} value={x.id}>{x.name}</option>)}
          </SelectField>
        )}
        <Field label="Fecha" name="workDate" type="date" value={workDate} required onChange={(e) => setWorkDate(e.target.value)} />
        <div className="grid grid-cols-2 gap-3">
          <Field label="Desde" name="startTime" type="time" value={startTime} required onChange={(e) => setStartTime(e.target.value)} />
          <Field label="Hasta" name="endTime" type="time" value={endTime} required onChange={(e) => setEndTime(e.target.value)} />
        </div>
        {hours != null && (
          <p className="text-slate-600">{hours} h{overnight && <span className="text-indigo-700"> · termina al día siguiente</span>}</p>
        )}
        {branches.length > 1 && (
          <SelectField label="Sucursal" name="branchId" value={branchId} onChange={(e) => setBranchId(e.target.value ? Number(e.target.value) : '')}>
            <option value="">La sucursal base de ese día</option>
            {branches.map((b) => <option key={b.id} value={b.id}>{b.name}</option>)}
          </SelectField>
        )}
        <div className="space-y-1">
          <label htmlFor="ot-reason" className="block font-medium text-slate-700">Motivo (opcional)</label>
          <textarea id="ot-reason" rows={2} maxLength={500} value={reason} onChange={(e) => setReason(e.target.value)}
                    className="block w-full rounded-lg border border-slate-300 px-3 py-2" />
        </div>
        {mode === 'request' && <p className="text-sm text-slate-600">El encargado recibe un aviso y la aprueba o la rechaza. Solo las aprobadas cuentan en tus estadísticas.</p>}
        <Button type="submit" disabled={busy || !startTime || !endTime || !workDate}>
          {busy ? 'Guardando…' : mode === 'record' ? 'Cargar (queda aprobada)' : 'Enviar pedido'}
        </Button>
      </form>
    </Modal>
  )
}
