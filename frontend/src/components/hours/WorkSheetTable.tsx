import { useState, type FormEvent } from 'react'
import { ApiError } from '../../services/api'
import { confirmAction } from '../confirm'
import { workRecordsApi } from '../../services/hours'
import type { Attendance, SheetRow, WorkRecord, WorkSheet } from '../../types/hours'
import { hhmm, shortDate, timeRange, todayIso, weekdayShort } from '../../utils/dates'
import { Alert, Button, Field, Modal, SelectField } from '../ui'

interface Props {
  sheet: WorkSheet
  editable: boolean
  showName: boolean
  employees?: { id: number; name: string }[]
  onChange: () => void
}

const diffCls = (d: number) => (d === 0 ? 'text-slate-500' : d > 0 ? 'text-sky-700' : 'text-amber-700')
const signed = (d: number) => `${d > 0 ? '+' : ''}${Math.round(d * 10) / 10}`
const PAGE = 100
const SOURCE: Record<string, string> = { CLOCK: 'fichaje', IMPORT: 'importado' }

/** Franja registrada; un fichaje abierto se muestra «en curso». */
function RecordTimes({ w }: { w: WorkRecord }) {
  return (
    <>
      {hhmm(w.startTime)}–{w.open ? <span className="text-green-700">en curso</span> : <>{hhmm(w.endTime)}{w.overnight && ' (+1)'}</>}
      {!w.open && <span className="text-slate-400"> · {w.hours} h</span>}
      {SOURCE[w.source] && <span className="ml-1.5 rounded bg-slate-100 px-1.5 py-0.5 text-[11px] font-medium text-slate-600">{SOURCE[w.source]}</span>}
    </>
  )
}

/** Llegada tarde / salida anticipada por encima de la tolerancia. */
function AttendanceBadges({ a, tolerance }: { a: Attendance; tolerance: number }) {
  const late = a.lateMinutes > tolerance, early = a.earlyLeaveMinutes > tolerance
  if (!late && !early) return null
  return (
    <span className="mt-0.5 flex flex-wrap gap-1">
      {late && <span className="rounded bg-amber-100 px-1.5 py-0.5 text-[11px] font-medium text-amber-800">Tarde {a.lateMinutes} min</span>}
      {early && <span className="rounded bg-amber-100 px-1.5 py-0.5 text-[11px] font-medium text-amber-800">Salió {a.earlyLeaveMinutes} min antes</span>}
    </span>
  )
}

/** Horas trabajadas (a mano, fichadas o importadas) frente a las programadas, turno por turno. El encargado confirma o corrige. */
export default function WorkSheetTable({ sheet, editable, showName, employees = [], onChange }: Props) {
  const [selected, setSelected] = useState<Set<number>>(new Set())
  const [editing, setEditing] = useState<{ key: string; start: string; end: string } | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [notice, setNotice] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const [adding, setAdding] = useState(false)
  // Con cientos de turnos se muestran de a tandas: dibujarlos todos traba la pantalla
  const [visible, setVisible] = useState(PAGE)

  const pending = sheet.rows.filter((r) => !r.record && r.attendance.status !== 'ABSENT')

  async function run(action: () => Promise<unknown>, ok?: string) {
    setBusy(true)
    setError(null)
    setNotice(null)
    try {
      await action()
      if (ok) setNotice(ok)
      setEditing(null)
      setSelected(new Set())
      onChange()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'No se pudo conectar con el servidor.')
    } finally {
      setBusy(false)
    }
  }

  async function confirmIds(ids: number[]) {
    await run(async () => {
      const r = await workRecordsApi.confirm(ids)
      setNotice(`${r.created} turno(s) registrados según lo programado${r.skipped ? `, ${r.skipped} omitidos` : ''}.`)
    })
  }

  function saveEdit(row: SheetRow | null, rec: WorkRecord | null) {
    if (!editing) return
    if (rec) run(() => workRecordsApi.update(rec.id, editing.start, editing.end, rec.notes ?? ''))
    else if (row) run(() => workRecordsApi.create({ shiftId: row.shiftId, startTime: editing.start, endTime: editing.end }))
  }

  const timeInputs = (row: SheetRow | null, rec: WorkRecord | null) => editing && (
    <span className="flex flex-wrap items-center gap-1">
      <input type="time" aria-label="Entrada" value={editing.start} onChange={(e) => setEditing({ ...editing, start: e.target.value })}
             className="rounded border border-slate-300 px-1 py-0.5" />
      <input type="time" aria-label="Salida" value={editing.end} onChange={(e) => setEditing({ ...editing, end: e.target.value })}
             className="rounded border border-slate-300 px-1 py-0.5" />
      <button disabled={busy || !editing.start || !editing.end} onClick={() => saveEdit(row, rec)}
              className="rounded bg-indigo-600 px-2 py-0.5 text-white disabled:opacity-50">Guardar</button>
      <button onClick={() => setEditing(null)} className="px-1 text-slate-500">Cancelar</button>
    </span>
  )

  const actions = 'text-xs font-medium link disabled:opacity-50'

  return (
    <div className="space-y-3">
      {error && <Alert>{error}</Alert>}
      {notice && <p className="rounded-lg bg-green-50 px-3 py-2 text-sm text-green-800" role="status">{notice}</p>}
      {editable && (
        <div className="flex flex-wrap items-center gap-2 text-sm">
          <Button disabled={busy || pending.length === 0} onClick={() => confirmIds(pending.map((r) => r.shiftId))}>
            Confirmar los {pending.length} pendientes según lo programado
          </Button>
          {selected.size > 0 && (
            <button disabled={busy} onClick={() => confirmIds([...selected])}
                    className="rounded-lg border border-indigo-300 bg-surface px-3 py-2 font-medium text-indigo-700 hover:bg-indigo-50">
              Confirmar {selected.size} seleccionados
            </button>
          )}
          <button onClick={() => setAdding(true)} className="rounded-lg border border-slate-300 bg-surface px-3 py-2 font-medium hover:bg-slate-50">
            Agregar horas sin turno
          </button>
        </div>
      )}

      <div className="overflow-x-auto rounded-xl border border-slate-200 bg-surface">
        <table className="w-full text-sm">
          <thead className="bg-slate-50 text-left text-xs uppercase text-slate-500">
            <tr>
              {editable && <th className="w-8 px-3 py-2"><span className="sr-only">Seleccionar</span></th>}
              <th className="px-3 py-2">Día</th>
              {showName && <th className="px-3 py-2">Empleado</th>}
              <th className="px-3 py-2">Programado</th>
              <th className="px-3 py-2">Registrado</th>
              <th className="px-3 py-2 text-right">Dif.</th>
              {editable && <th className="px-3 py-2"><span className="sr-only">Acciones</span></th>}
            </tr>
          </thead>
          <tbody className="divide-y divide-slate-100">
            {sheet.rows.length === 0 && (
              <tr><td colSpan={7} className="px-3 py-4 text-slate-500">No hay turnos publicados ya ocurridos en este período.</td></tr>
            )}
            {sheet.rows.slice(0, visible).map((r) => {
              const key = `s${r.shiftId}`
              const absent = r.attendance.status === 'ABSENT'
              const closed = r.record != null && !r.record.open
              const diff = closed ? r.record!.hours - r.scheduledHours : 0
              return (
                <tr key={key} className={!r.record && !absent ? 'bg-amber-50/40' : ''}>
                  {editable && (
                    <td className="px-3 py-2">
                      {!r.record && !absent && (
                        <input type="checkbox" aria-label={`Seleccionar ${r.employeeName} ${r.workDate}`} checked={selected.has(r.shiftId)}
                               onChange={(e) => { const s = new Set(selected); if (e.target.checked) s.add(r.shiftId); else s.delete(r.shiftId); setSelected(s) }} />
                      )}
                    </td>
                  )}
                  <td className="whitespace-nowrap px-3 py-2">{weekdayShort(r.workDate)} {shortDate(r.workDate)}</td>
                  {showName && <td className="px-3 py-2">{r.employeeName}<span className="block text-xs text-slate-500">{r.branchName}</span></td>}
                  <td className="whitespace-nowrap px-3 py-2 tabular-nums">{timeRange(r)} <span className="text-slate-400">· {r.scheduledHours} h</span></td>
                  <td className="whitespace-nowrap px-3 py-2 tabular-nums">
                    {editing?.key === key ? timeInputs(r, r.record) : r.record ? (
                      <><RecordTimes w={r.record} />{!r.secondRecord && <AttendanceBadges a={r.attendance} tolerance={sheet.totals.toleranceMinutes} />}</>
                    ) : absent ? <span className="rounded border-l-4 border-absence-bar bg-absence px-1.5 py-0.5 text-xs font-semibold text-absence-text">Ausente</span>
                      : <span className="text-amber-700">Sin registrar</span>}
                    {r.breakStart && r.record && (editing?.key === `${key}:2` ? <span className="mt-1 block">{timeInputs(r, r.secondRecord)}</span> : (
                      <span className="mt-1 block">
                        {r.secondRecord ? <RecordTimes w={r.secondRecord} /> : <span className="text-amber-700">2.º tramo sin registrar</span>}
                        {editable && (
                          <button className="ml-2 text-xs font-medium link"
                                  onClick={() => setEditing({ key: `${key}:2`, start: hhmm(r.secondRecord?.startTime ?? r.breakEnd), end: hhmm(r.secondRecord?.endTime ?? r.endTime) })}>
                            {r.secondRecord ? 'Corregir' : 'Registrar'}
                          </button>
                        )}
                        {r.secondRecord && <AttendanceBadges a={r.attendance} tolerance={sheet.totals.toleranceMinutes} />}
                      </span>
                    ))}
                  </td>
                  <td className={`px-3 py-2 text-right tabular-nums ${diffCls(diff)}`}>{closed ? signed(diff) : '—'}</td>
                  {editable && (
                    <td className="whitespace-nowrap px-3 py-2 text-right">
                      {editing?.key !== key && (r.record ? (
                        <span className="flex justify-end gap-3">
                          <button className={actions} onClick={() => setEditing({ key, start: hhmm(r.record!.startTime), end: hhmm(r.record!.endTime) })}>{r.record.open ? 'Cerrar' : 'Corregir'}</button>
                          <button className="text-xs text-slate-500 hover:text-red-700" disabled={busy}
                                  onClick={async () => { if (await confirmAction({ title: '¿Quitar el registro de este turno?', text: 'El turno vuelve a quedar sin registrar.', action: 'Quitar registro' })) run(() => workRecordsApi.remove(r.record!.id)) }}>Quitar</button>
                        </span>
                      ) : (
                        <span className="flex justify-end gap-3">
                          {!absent && <button className={actions} disabled={busy} onClick={() => confirmIds([r.shiftId])}>Confirmar</button>}
                          <button className={actions} onClick={() => setEditing({ key, start: hhmm(r.startTime), end: hhmm(r.breakStart ?? r.endTime) })}>{absent ? 'Trabajó una parte' : 'Otro horario'}</button>
                        </span>
                      ))}
                    </td>
                  )}
                </tr>
              )
            })}
            {sheet.rows.length > visible && (
              <tr><td colSpan={7} className="px-3 py-3 text-center">
                <button className="link font-medium" onClick={() => setVisible(visible + PAGE)}>
                  Mostrar más ({sheet.rows.length - visible} turnos restantes)
                </button>
              </td></tr>
            )}
          </tbody>
          <tfoot className="bg-slate-50 text-sm font-semibold">
            <tr>
              {editable && <td />}
              <td className="px-3 py-2" colSpan={showName ? 2 : 1}>Total</td>
              <td className="px-3 py-2 tabular-nums">{sheet.totals.scheduledHours} h</td>
              <td className="px-3 py-2 tabular-nums">{sheet.totals.workedHours} h</td>
              <td className={`px-3 py-2 text-right tabular-nums ${diffCls(sheet.totals.workedHours - sheet.totals.scheduledHours)}`}>
                {signed(sheet.totals.workedHours - sheet.totals.scheduledHours)}
              </td>
              {editable && <td />}
            </tr>
          </tfoot>
        </table>
      </div>
      {(sheet.totals.late > 0 || sheet.totals.earlyLeave > 0 || sheet.totals.open > 0) && (
        <p className="text-xs text-slate-600">
          {[sheet.totals.late > 0 && `${sheet.totals.late} llegada(s) tarde`, sheet.totals.earlyLeave > 0 && `${sheet.totals.earlyLeave} salida(s) anticipada(s)`,
            sheet.totals.open > 0 && `${sheet.totals.open} fichaje(s) sin salida`].filter(Boolean).join(' · ')}
          <span className="text-slate-400"> (tolerancia de {sheet.totals.toleranceMinutes} min)</span>
        </p>
      )}
      {sheet.totals.pending > 0 && (
        <p className="text-xs text-amber-700">{sheet.totals.pending} turno(s) sin registrar: la diferencia los cuenta como no trabajados hasta que se registren.</p>
      )}

      {sheet.extra.length > 0 && (
        <section className="space-y-2">
          <h3 className="text-sm font-semibold">Horas sin turno asociado</h3>
          <ul className="divide-y divide-slate-100 rounded-xl border border-slate-200 bg-surface text-sm">
            {sheet.extra.map((w) => {
              const key = `w${w.id}`
              return (
                <li key={key} className="flex flex-wrap items-center justify-between gap-2 px-3 py-2">
                  <span>
                    {weekdayShort(w.workDate)} {shortDate(w.workDate)}{showName && ` · ${w.employeeName}`} ·{' '}
                    {editing?.key === key ? timeInputs(null, w) : <span className="tabular-nums"><RecordTimes w={w} /></span>}
                    {w.notes && <span className="text-slate-500"> · {w.notes}</span>}
                  </span>
                  {editable && editing?.key !== key && (
                    <span className="flex gap-3">
                      <button className={actions} onClick={() => setEditing({ key, start: hhmm(w.startTime), end: hhmm(w.endTime) })}>{w.open ? 'Cerrar' : 'Corregir'}</button>
                      <button className="text-xs text-slate-500 hover:text-red-700" disabled={busy}
                              onClick={async () => { if (await confirmAction({ title: '¿Quitar este registro?', text: 'Esas horas dejan de contar como trabajadas.', action: 'Quitar registro' })) run(() => workRecordsApi.remove(w.id)) }}>Quitar</button>
                    </span>
                  )}
                </li>
              )
            })}
          </ul>
        </section>
      )}
      {adding && <LooseRecordForm employees={employees} onDone={onChange} onClose={() => setAdding(false)} />}
    </div>
  )
}

function LooseRecordForm({ employees, onDone, onClose }: { employees: { id: number; name: string }[]; onDone: () => void; onClose: () => void }) {
  const [membershipId, setMembershipId] = useState<number | ''>('')
  const [workDate, setWorkDate] = useState(todayIso())
  const [startTime, setStartTime] = useState('')
  const [endTime, setEndTime] = useState('')
  const [notes, setNotes] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  async function submit(e: FormEvent) {
    e.preventDefault()
    if (membershipId === '') { setError('Elegí el empleado.'); return }
    setBusy(true)
    setError(null)
    try {
      await workRecordsApi.create({ membershipId, workDate, startTime, endTime, notes: notes.trim() })
      onDone()
      onClose()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'No se pudo conectar con el servidor.')
    } finally {
      setBusy(false)
    }
  }

  return (
    <Modal title="Agregar horas sin turno" onClose={onClose}>
      <form onSubmit={submit} className="space-y-4 text-sm" noValidate>
        {error && <Alert>{error}</Alert>}
        <p className="text-slate-600">Para horas trabajadas fuera de lo planificado (p. ej. un reemplazo). Las horas extras se cargan aparte.</p>
        <SelectField label="Empleado" name="membershipId" value={membershipId} onChange={(e) => setMembershipId(e.target.value ? Number(e.target.value) : '')}>
          <option value="">Elegí…</option>
          {employees.map((x) => <option key={x.id} value={x.id}>{x.name}</option>)}
        </SelectField>
        <Field label="Fecha" name="workDate" type="date" max={todayIso()} value={workDate} onChange={(e) => setWorkDate(e.target.value)} />
        <div className="grid grid-cols-2 gap-3">
          <Field label="Entrada" name="startTime" type="time" value={startTime} onChange={(e) => setStartTime(e.target.value)} />
          <Field label="Salida" name="endTime" type="time" value={endTime} onChange={(e) => setEndTime(e.target.value)} />
        </div>
        <Field label="Nota (opcional)" name="notes" value={notes} maxLength={500} onChange={(e) => setNotes(e.target.value)} />
        <Button type="submit" disabled={busy || !startTime || !endTime}>{busy ? 'Guardando…' : 'Registrar'}</Button>
      </form>
    </Modal>
  )
}
