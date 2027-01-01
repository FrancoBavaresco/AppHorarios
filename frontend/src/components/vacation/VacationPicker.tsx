import { useMemo, useState } from 'react'
import type { Occupied, VacationPeriod } from '../../types/vacation'
import { WEEKDAY_HEADERS, monthLabel, shiftMonth, todayIso, weeksOfMonth } from '../../utils/dates'

export interface Range { from: string | null; to: string | null }

/** Días de un rango (inclusive). */
export function daysBetween(from: string, to: string) {
  const a = new Date(from + 'T00:00:00'), b = new Date(to + 'T00:00:00')
  return Math.round((b.getTime() - a.getTime()) / 86_400_000) + 1
}

const covers = (o: { startsOn: string; endsOn: string }, d: string) => d >= o.startsOn && d <= o.endsOn

/**
 * Calendario para elegir las vacaciones dentro de un período: primer clic = desde, segundo = hasta.
 * Los días sin lugar en la sucursal (cupo completo con pedidos de otros) no se pueden elegir.
 */
export default function VacationPicker({ period, occupied, max, value, onChange }: {
  period: VacationPeriod; occupied: Occupied[]; max: number; value: Range; onChange: (r: Range) => void
}) {
  const today = todayIso()
  const firstPick = period.startsOn > today ? period.startsOn : today
  const [ym, setYm] = useState(() => ({ year: Number(firstPick.slice(0, 4)), month: Number(firstPick.slice(5, 7)) }))
  const [hover, setHover] = useState<string | null>(null)
  const others = useMemo(() => occupied.filter((o) => !o.mine), [occupied])
  const mine = useMemo(() => occupied.filter((o) => o.mine), [occupied])

  const taken = (d: string) => others.filter((o) => covers(o, d)).length
  const full = (d: string) => taken(d) >= max
  const selectable = (d: string) => d >= firstPick && d <= period.endsOn && !full(d) && !mine.some((o) => covers(o, d))

  const minYm = period.startsOn.slice(0, 7) < today.slice(0, 7) ? today.slice(0, 7) : period.startsOn.slice(0, 7)
  const maxYm = period.endsOn.slice(0, 7)
  const cur = `${ym.year}-${String(ym.month).padStart(2, '0')}`

  // Rango que se ve: el elegido o, mientras falta el fin, hasta el día bajo el mouse
  const end = value.to ?? (value.from && hover && hover >= value.from ? hover : null)
  const inRange = (d: string) => value.from != null && (d === value.from || (end != null && d >= value.from && d <= end))
  // Si el rango que se está armando atraviesa un día sin lugar, se corta ahí
  const blockedBetween = (a: string, b: string) => {
    for (let d = a; d <= b; d = nextDay(d)) if (!selectable(d)) return true
    return false
  }

  function pick(d: string) {
    if (!selectable(d)) return
    if (!value.from || value.to || d < value.from) { onChange({ from: d, to: null }); return }
    if (blockedBetween(value.from, d)) { onChange({ from: d, to: null }); return }
    onChange({ from: value.from, to: d })
  }

  const btn = 'rounded-md border border-slate-300 bg-surface px-2.5 py-1 text-sm disabled:opacity-30 max-sm:min-h-11 max-sm:min-w-11'
  return (
    <div className="select-none">
      <div className="mb-2 flex items-center justify-between">
        <button type="button" className={btn} aria-label="Mes anterior" disabled={cur <= minYm}
                onClick={() => setYm(shiftMonth(ym.year, ym.month, -1))}>‹</button>
        <span className="font-semibold">{monthLabel(ym.year, ym.month)}</span>
        <button type="button" className={btn} aria-label="Mes siguiente" disabled={cur >= maxYm}
                onClick={() => setYm(shiftMonth(ym.year, ym.month, 1))}>›</button>
      </div>
      <div className="grid grid-cols-7 gap-1 text-center text-xs font-semibold uppercase text-slate-500">
        {WEEKDAY_HEADERS.map((h) => <span key={h} className="py-1">{h}</span>)}
      </div>
      <div className="grid grid-cols-7 gap-1" onMouseLeave={() => setHover(null)}>
        {weeksOfMonth(ym.year, ym.month).flat().map((d) => {
          const outside = d.slice(0, 7) !== cur
          if (outside) return <span key={d} />
          const ok = selectable(d)
          const own = mine.find((o) => covers(o, d))
          const sel = inRange(d)
          const edge = d === value.from || d === end
          const n = taken(d)
          const outOfPeriod = d < period.startsOn || d > period.endsOn || d < today
          let cls = 'bg-surface text-slate-900 ring-1 ring-slate-200 hover:ring-2 hover:ring-indigo-400'
          let title = 'Libre'
          if (outOfPeriod) { cls = 'text-slate-300'; title = 'Fuera del período' }
          else if (own) { cls = own.status === 'APPROVED' ? 'bg-vacation text-vacation-text ring-1 ring-vacation-bar' : 'bg-amber-50 text-amber-800 ring-1 ring-amber-300'; title = own.status === 'APPROVED' ? 'Tus vacaciones aprobadas' : 'Tu pedido pendiente' }
          else if (full(d)) { cls = 'bg-past text-slate-400 line-through'; title = 'Sin lugar: ya hay alguien de vacaciones en tu sucursal' }
          if (sel && ok) { cls = edge ? 'bg-indigo-600 font-bold text-white' : 'bg-indigo-100 text-indigo-800 ring-1 ring-indigo-200'; title = 'Elegido' }
          return (
            <button key={d} type="button" disabled={!ok} title={title} aria-label={`${d}: ${title}`} aria-pressed={sel}
                    onClick={() => pick(d)} onMouseEnter={() => setHover(d)}
                    className={`relative flex h-11 flex-col items-center justify-center rounded-md text-sm tabular-nums transition ${cls} ${ok ? 'cursor-pointer' : 'cursor-not-allowed'}`}>
              {Number(d.slice(8))}
              {!outOfPeriod && !own && max > 1 && n > 0 && !full(d) && !sel && (
                <span className="absolute bottom-0.5 text-[9px] leading-none text-slate-500">{n}/{max}</span>
              )}
            </button>
          )
        })}
      </div>
      <div className="mt-3 flex flex-wrap gap-x-4 gap-y-1 text-xs text-slate-600">
        <Legend cls="bg-surface ring-1 ring-slate-300" label="Libre" />
        <Legend cls="bg-indigo-600" label="Elegido" />
        <Legend cls="bg-past" label="Sin lugar" />
        <Legend cls="bg-amber-50 ring-1 ring-amber-300" label="Tu pedido pendiente" />
        <Legend cls="bg-vacation ring-1 ring-vacation-bar" label="Tus vacaciones" />
      </div>
    </div>
  )
}

function nextDay(iso: string) {
  const d = new Date(iso + 'T00:00:00')
  d.setDate(d.getDate() + 1)
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
}

function Legend({ cls, label }: { cls: string; label: string }) {
  return <span className="inline-flex items-center gap-1.5"><span className={`h-3 w-3 rounded-sm ${cls}`} />{label}</span>
}
