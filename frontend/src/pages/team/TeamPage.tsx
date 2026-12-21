import { useCallback, useEffect, useRef, useState } from 'react'
import SwapRequestDialog from '../../components/calendar/SwapRequestDialog'
import ScheduleGrid from '../../components/schedule/ScheduleGrid'
import { Alert, InfoNote } from '../../components/ui'
import { useAuth } from '../../hooks/useAuth'
import { ApiError } from '../../services/api'
import { calendarApi } from '../../services/calendar'
import type { CalendarShift, CalendarView } from '../../types/calendar'
import type { PlanEmployee, Shift } from '../../types/schedule'
import { manages } from '../../types/auth'
import { addDays, dayPhrase, lastDayOfMonth, mondayOf, monthLabel, monthName, shiftMonth, shortDate, todayIso, ymOf } from '../../utils/dates'

type Period = 'month' | 'week'

/**
 * RF-05: planilla de la sucursal (días en columnas, personas con turnos en filas), por mes o por semana.
 * Un empleado solo ve su sucursal y aquellas donde tiene turnos en el período (lo valida el backend).
 * Tocar un turno publicado y futuro propone un intercambio.
 */
export default function TeamPage() {
  const { me } = useAuth()
  const today = todayIso()
  const [period, setPeriod] = useState<Period>('month')
  const [ym, setYm] = useState({ year: Number(today.slice(0, 4)), month: Number(today.slice(5, 7)) })
  const [week, setWeek] = useState(mondayOf(today))
  const [branchId, setBranchId] = useState<number | null>(null)
  const [data, setData] = useState<CalendarView | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [swapWith, setSwapWith] = useState<CalendarShift | null>(null)
  const gridRef = useRef<HTMLDivElement>(null)

  const from = period === 'month' ? `${ym.year}-${String(ym.month).padStart(2, '0')}-01` : week
  const to = period === 'month' ? lastDayOfMonth(ym.year, ym.month) : addDays(week, 6)

  const load = useCallback(() => {
    setError(null)
    // Sin sucursal elegida, el backend devuelve las permitidas: se elige la propia (o la primera) y se vuelve a pedir
    calendarApi.view({ from, to, branchId: branchId ?? undefined })
      .then((v) => {
        const allowed = v.branches.map((b) => b.id)
        if (branchId == null || !allowed.includes(branchId)) {
          const own = v.people.find((p) => p.me)?.branchId
          const pick = own != null && allowed.includes(own) ? own : allowed[0] ?? null
          if (pick != null && pick !== branchId) { setBranchId(pick); return }
        }
        setData(v)
      })
      .catch((err) => {
        // Al cambiar de período, la sucursal elegida puede dejar de estar disponible: se vuelve a la propia
        if (err instanceof ApiError && err.status === 403 && branchId != null) { setBranchId(null); return }
        setError(err instanceof ApiError ? err.message : 'No se pudo cargar la planilla.')
      })
  }, [from, to, branchId])
  useEffect(() => { load() }, [load])

  // En el mes, la planilla arranca desplazada hasta hoy (la columna de nombres queda fija a la izquierda)
  useEffect(() => {
    const th = gridRef.current?.querySelector<HTMLElement>(`th[data-day="${today}"]`)
    const box = th?.closest<HTMLElement>('.overflow-x-auto')
    const names = box?.querySelector<HTMLElement>('th')
    if (th && box) box.scrollLeft = Math.max(0, th.offsetLeft - (names?.offsetWidth ?? 0) - 8)
  }, [data, today])

  function move(delta: number) {
    if (period === 'month') setYm(shiftMonth(ym.year, ym.month, delta))
    else setWeek(addDays(week, 7 * delta))
  }
  function goToday() {
    setYm({ year: Number(today.slice(0, 4)), month: Number(today.slice(5, 7)) })
    setWeek(mondayOf(today))
  }

  const days: string[] = []
  for (let d = from; d <= to; d = addDays(d, 1)) days.push(d)
  const byId = new Map((data?.shifts ?? []).map((s) => [s.id, s]))
  const employees: PlanEmployee[] = (data?.people ?? []).map((p) => ({
    membershipId: p.membershipId, firstName: p.me ? `${p.name} (vos)` : p.name, lastName: '', position: null,
    weeklyHours: null, active: true, floater: p.floater, staffType: p.staffType,
    otherBranch: branchId != null && p.branchId !== branchId ? p.branchName : null,
  }))
  const shifts: Shift[] = (data?.shifts ?? []).map((s) => ({ ...s, startsAt: null, endsAt: null }))
  const branches = data?.branches ?? []
  const branchName = branches.find((b) => b.id === branchId)?.name
  const isManager = manages(me?.role)

  // Planilla vacía: al empleado se le indica cuándo es su próximo turno publicado para saltar a ese período
  const [nextMine, setNextMine] = useState<string | null>(null)
  // Sin ningún turno publicado en el período (las filas del personal fijo aparecen igual, vacías)
  const empty = !!data && (employees.length === 0 || data.shifts.length === 0)
  useEffect(() => {
    setNextMine(null)
    if (!empty || isManager) return
    let stale = false
    calendarApi.around(from).then((r) => { if (!stale) setNextMine(r.next) }).catch(() => {})
    return () => { stale = true }
  }, [empty, isManager, from])
  const periodName = period === 'month' ? `En ${monthName(ym.month)}` : from <= today && today <= to ? 'Esta semana' : `Del ${shortDate(from)} al ${shortDate(to)}`
  function goTo(iso: string) {
    if (period === 'month') setYm(ymOf(iso))
    else setWeek(mondayOf(iso))
  }

  return (
    <div className="space-y-4">
      <div>
        <h1 className="text-2xl font-bold">Compañeros</h1>
        <p className="text-sm text-slate-500">
          Planilla de {branchName ?? 'tu sucursal'}: cada fila es una persona con turnos publicados en el período.
        </p>
      </div>

      <div className="flex flex-wrap items-center gap-3 text-sm">
        {branches.length > 1 && (
          <label className="flex items-center gap-2">
            <span className="font-medium text-slate-700">Sucursal</span>
            <select value={branchId ?? ''} onChange={(e) => setBranchId(Number(e.target.value))}
                    className="rounded-lg border border-slate-300 bg-surface px-3 py-2">
              {branches.map((b) => <option key={b.id} value={b.id}>{b.name}</option>)}
            </select>
          </label>
        )}
        <div className="flex rounded-lg border border-slate-300 bg-surface p-0.5" role="tablist" aria-label="Período">
          {(['month', 'week'] as const).map((k) => (
            <button key={k} role="tab" aria-selected={period === k} onClick={() => setPeriod(k)}
                    className={`rounded-md px-3 py-1.5 ${period === k ? 'bg-indigo-600 text-white' : 'text-slate-600'}`}>
              {k === 'month' ? 'Mes' : 'Semana'}
            </button>
          ))}
        </div>
        <div className="flex items-center gap-1">
          <button className="rounded-md border border-slate-300 bg-surface px-2 py-2" aria-label="Anterior" onClick={() => move(-1)}>‹</button>
          <span className="min-w-32 px-1 text-center font-medium">
            {period === 'month' ? monthLabel(ym.year, ym.month) : `${shortDate(from)} – ${shortDate(to)}`}
          </span>
          <button className="rounded-md border border-slate-300 bg-surface px-2 py-2" aria-label="Siguiente" onClick={() => move(1)}>›</button>
          <button className="ml-1 text-indigo-600 hover:underline" onClick={goToday}>Hoy</button>
        </div>
      </div>

      {error && <Alert>{error}</Alert>}
      {!data ? <p className="text-slate-500">Cargando…</p> : empty ? (
        nextMine && nextMine > to ? (
          <InfoNote action={period === 'month' ? `Ver ${monthName(ymOf(nextMine).month)}` : 'Ver esa semana'} onAction={() => goTo(nextMine)}>
            {periodName} todavía no hay turnos publicados en {branchName ?? 'esta sucursal'}. Tu próximo turno es <strong>{dayPhrase(nextMine)}</strong>.
          </InfoNote>
        ) : (
          <InfoNote>
            {periodName} todavía no hay turnos publicados en {branchName ?? 'esta sucursal'}.{' '}
            {isManager ? 'Se ven acá cuando publicás el horario desde Sucursales.' : 'Cuando tu encargado publique el horario te va a llegar un aviso.'}
          </InfoNote>
        )
      ) : (
        <div ref={gridRef}><ScheduleGrid days={days} employees={employees} shifts={shifts} shiftTypes={data.shiftTypes} issues={[]} editable={false}
                      onShiftClick={(s) => { const c = byId.get(s.id); if (c?.swappable) setSwapWith(c) }} /></div>
      )}
      <p className="text-xs text-slate-500">
        {manages(me?.role)
          ? 'Vista de lectura de lo publicado. Para planificar, usá Sucursales.'
          : 'Ves la planilla de tu sucursal y la de las sucursales donde tengas turnos. Tocá un turno publicado y futuro para proponer un intercambio.'}
      </p>
      {swapWith && <SwapRequestDialog fixed={swapWith} onDone={load} onClose={() => setSwapWith(null)} />}
    </div>
  )
}
