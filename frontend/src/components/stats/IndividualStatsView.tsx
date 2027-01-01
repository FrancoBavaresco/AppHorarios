import type { IndividualStats } from '../../types/hours'
import { useState } from 'react'
import { shortDate, weekdayShort } from '../../utils/dates'
import { Card, Tabs } from '../ui'
import { TrendChart } from './charts'
import StatTiles, { StatCounts } from './StatTiles'

/** Estadísticas de una persona en un mes: indicadores, evolución y detalle día por día. */
export default function IndividualStatsView({ stats: s }: { stats: IndividualStats }) {
  const [tab, setTab] = useState<'summary' | 'days'>('summary')
  return (
    <div className="space-y-4">
      <Tabs label="Estadísticas" value={tab} onChange={setTab} tabs={[['summary', 'Resumen'], ['days', 'Día por día']]} />
      {tab === 'summary' && <>
      <StatTiles s={s.summary} expectedHours={s.expectedHours}
                 pendingOvertime={s.pendingOvertimeHours ? `Aprobadas · ${s.pendingOvertimeHours} h pendientes` : 'Aprobadas'} />
        <Card className="min-w-0">
          <h2 className="mb-2 font-semibold">Últimos 6 meses</h2>
          <TrendChart data={s.trend} />
        </Card>
      </>}
      {tab === 'days' && <>
        <StatCounts s={s.summary} />
        <Card className="min-w-0 p-0">
          <h2 className="px-4 pt-4 font-semibold">Día por día</h2>
          {s.days.length === 0 ? <p className="px-4 py-3 text-sm text-slate-500">Sin turnos ni horas en {s.periodLabel}.</p> : (
            <div>
              <table className="w-full text-sm">
                <thead className="text-left text-xs uppercase text-slate-500">
                  <tr><th className="px-4 py-2">Día</th><th className="px-2 py-2">Turno</th>
                    <th className="px-2 py-2 text-right">Prog.</th><th className="px-2 py-2 text-right">Reg.</th><th className="px-4 py-2 text-right">Extra</th></tr>
                </thead>
                <tbody className="divide-y divide-slate-100">
                  {s.days.map((d) => (
                    <tr key={d.date} className={d.date > s.today ? 'text-slate-400' : ''}>
                      <td className="whitespace-nowrap px-4 py-1.5">{weekdayShort(d.date)} {shortDate(d.date)}</td>
                      <td className={`px-2 py-1.5 ${d.dayOff ? 'italic text-slate-500' : ''}`}>{d.label}{d.branchName && <span className="block text-xs text-slate-500">{d.branchName}</span>}</td>
                      <td className="px-2 py-1.5 text-right tabular-nums">{d.scheduledHours || '—'}</td>
                      <td className="px-2 py-1.5 text-right tabular-nums">{d.workedHours || '—'}</td>
                      <td className="px-4 py-1.5 text-right tabular-nums">{d.overtimeHours || '—'}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </Card>
      </>}
    </div>
  )
}
