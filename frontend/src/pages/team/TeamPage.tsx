import { useCallback, useEffect, useRef, useState } from 'react'
import SwapRequestDialog from '../../components/calendar/SwapRequestDialog'
import ScheduleGrid from '../../components/schedule/ScheduleGrid'
import { Alert, Card } from '../../components/ui'
import { calendarApi } from '../../services/calendar'
import type { CalendarShift, CalendarView } from '../../types/calendar'
import type { PlanEmployee, Shift } from '../../types/schedule'
import { addDays, mondayOf, shortDate, todayIso } from '../../utils/dates'

const SPAN = { week: 7, fortnight: 14 } as const

/** RF-05: horario de los compañeros, filtrable por sucursal, persona y fecha. Tocar un turno propone un intercambio. */
export default function TeamPage() {
  const [start, setStart] = useState(mondayOf(todayIso()))
  const [span, setSpan] = useState<keyof typeof SPAN>('week')
  const [branchId, setBranchId] = useState<number | ''>('')
  const [person, setPerson] = useState<number | ''>('')
  const [data, setData] = useState<CalendarView | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [swapWith, setSwapWith] = useState<CalendarShift | null>(null)
  const defaulted = useRef(false)

  const to = addDays(start, SPAN[span] - 1)
  const load = useCallback(() => {
    calendarApi.view({ from: start, to, branchId: branchId || undefined, membershipId: person || undefined })
      .then((v) => {
        // La primera vez se muestra la sucursal de la persona
        const mine = v.people.find((p) => p.me)
        if (!defaulted.current && mine?.branchId && v.branches.length > 1) {
          defaulted.current = true
          setBranchId(mine.branchId)
          return
        }
        defaulted.current = true
        setData(v)
      })
      .catch(() => setError('No se pudo cargar el horario.'))
  }, [start, to, branchId, person])
  useEffect(() => { load() }, [load])

  const days = Array.from({ length: SPAN[span] }, (_, i) => addDays(start, i))
  const byId = new Map((data?.shifts ?? []).map((s) => [s.id, s]))
  const employees: PlanEmployee[] = (data?.people ?? []).map((p) => ({
    membershipId: p.membershipId, firstName: p.me ? `${p.name} (vos)` : p.name, lastName: '', position: null,
    weeklyHours: null, active: true, floater: p.floater, otherBranch: branchId && p.branchId !== branchId ? p.branchName : null,
  }))
  const shifts: Shift[] = (data?.shifts ?? []).map((s) => ({ ...s, startsAt: null, endsAt: null }))

  return (
    <div className="space-y-4">
      <h1 className="text-2xl font-bold">Compañeros</h1>
      <div className="flex flex-wrap items-end gap-3 text-sm">
        {data && data.branches.length > 1 && (
          <label className="space-y-1">
            <span className="block font-medium text-slate-700">Sucursal</span>
            <select value={branchId} onChange={(e) => { setBranchId(e.target.value ? Number(e.target.value) : ''); setPerson('') }}
                    className="rounded-lg border border-slate-300 bg-surface px-3 py-2">
              <option value="">Todas</option>
              {data.branches.map((b) => <option key={b.id} value={b.id}>{b.name}</option>)}
            </select>
          </label>
        )}
        <label className="space-y-1">
          <span className="block font-medium text-slate-700">Empleado</span>
          <select value={person} onChange={(e) => setPerson(e.target.value ? Number(e.target.value) : '')}
                  className="rounded-lg border border-slate-300 bg-surface px-3 py-2">
            <option value="">Todos</option>
            {(data?.people ?? []).map((p) => <option key={p.membershipId} value={p.membershipId}>{p.name}{p.me ? ' (vos)' : ''}</option>)}
          </select>
        </label>
        <label className="space-y-1">
          <span className="block font-medium text-slate-700">Desde</span>
          <input type="date" value={start} onChange={(e) => e.target.value && setStart(e.target.value)}
                 className="rounded-lg border border-slate-300 bg-surface px-3 py-2" />
        </label>
        <div className="flex rounded-lg border border-slate-300 bg-surface p-0.5" role="tablist" aria-label="Período">
          {(['week', 'fortnight'] as const).map((k) => (
            <button key={k} role="tab" aria-selected={span === k} onClick={() => setSpan(k)}
                    className={`rounded-md px-3 py-1.5 ${span === k ? 'bg-indigo-600 text-white' : 'text-slate-600'}`}>
              {k === 'week' ? '7 días' : '14 días'}
            </button>
          ))}
        </div>
        <div className="flex items-center gap-1">
          <button className="rounded-md border border-slate-300 bg-surface px-2 py-2" aria-label="Anterior" onClick={() => setStart(addDays(start, -SPAN[span]))}>‹</button>
          <span className="px-1">{shortDate(start)} – {shortDate(to)}</span>
          <button className="rounded-md border border-slate-300 bg-surface px-2 py-2" aria-label="Siguiente" onClick={() => setStart(addDays(start, SPAN[span]))}>›</button>
        </div>
      </div>

      {error && <Alert>{error}</Alert>}
      {!data ? <p className="text-slate-500">Cargando…</p> : employees.length === 0 ? (
        <Card><p className="text-sm text-slate-500">No hay personal con turnos publicados en este período.</p></Card>
      ) : (
        <ScheduleGrid days={days} employees={employees} shifts={shifts} shiftTypes={data.shiftTypes} issues={[]} editable={false}
                      onShiftClick={(s) => { const c = byId.get(s.id); if (c?.swappable) setSwapWith(c) }} />
      )}
      <p className="text-xs text-slate-500">
        Los empleados ven solo horarios publicados. Tocá un turno publicado y futuro para proponer un intercambio
        (si es tuyo, elegís el de un compañero; si es de otro, elegís cuál de los tuyos ofrecés).
      </p>
      {swapWith && <SwapRequestDialog fixed={swapWith} onDone={load} onClose={() => setSwapWith(null)} />}
    </div>
  )
}
