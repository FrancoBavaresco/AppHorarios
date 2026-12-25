import { monthLabel, shiftMonth, todayIso } from '../utils/dates'

export interface YearMonth { year: number; month: number }

export const currentMonth = (): YearMonth => {
  const t = todayIso()
  return { year: Number(t.slice(0, 4)), month: Number(t.slice(5, 7)) }
}

/** Navegación por meses: ‹ Mes año › y «Este mes». */
export default function MonthNav({ value, onChange }: { value: YearMonth; onChange: (v: YearMonth) => void }) {
  const btn = 'rounded-md border border-slate-300 bg-surface px-2 py-1.5 max-sm:min-h-11 max-sm:min-w-11'
  return (
    <div className="flex items-center gap-1 text-sm">
      <button className={btn} aria-label="Mes anterior" onClick={() => onChange(shiftMonth(value.year, value.month, -1))}>‹</button>
      <span className="min-w-32 px-1 text-center font-medium">{monthLabel(value.year, value.month)}</span>
      <button className={btn} aria-label="Mes siguiente" onClick={() => onChange(shiftMonth(value.year, value.month, 1))}>›</button>
      <button className="ml-1 text-sm text-indigo-600 hover:underline max-sm:min-h-11" onClick={() => onChange(currentMonth())}>Este mes</button>
    </div>
  )
}
