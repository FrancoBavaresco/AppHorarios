import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { Card, SelectField } from '../../components/ui'
import { schedulesApi } from '../../services/schedules'
import type { Branch } from '../../types/branch'
import type { ScheduleStats, ScheduleSummary } from '../../types/schedule'
import { dayNum, isWeekend, monthLabel, weekdayShort } from '../../utils/dates'

const fmt = (n: number) => n.toLocaleString('es-AR', { maximumFractionDigits: 1 })

/** Estadísticas de planificación de la sucursal, por mes. Horas trabajadas y extras: Fase 5. */
export default function BranchStats({ branch }: { branch: Branch }) {
  const [schedules, setSchedules] = useState<ScheduleSummary[] | null>(null)
  const [selected, setSelected] = useState<number | null>(null)
  const [stats, setStats] = useState<ScheduleStats | null>(null)

  useEffect(() => {
    schedulesApi.list(branch.id).then((l) => {
      setSchedules(l)
      setSelected(l[0]?.id ?? null)
    }).catch(() => setSchedules([]))
  }, [branch.id])

  useEffect(() => {
    if (selected == null) return
    setStats(null)
    schedulesApi.stats(selected).then(setStats).catch(() => setStats(null))
  }, [selected])

  if (!schedules) return <p className="text-slate-500">Cargando…</p>
  if (schedules.length === 0) return <Card><p className="text-sm text-slate-500">Todavía no hay calendarios en esta sucursal.</p></Card>

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-end gap-3">
        <div className="w-56">
          <SelectField label="Mes" name="schedule" value={selected ?? ''} onChange={(e) => setSelected(Number(e.target.value))}>
            {schedules.map((s) => <option key={s.id} value={s.id}>{monthLabel(s.year, s.month)}{s.status === 'DRAFT' ? ' (borrador)' : ''}</option>)}
          </SelectField>
        </div>
        {selected && <Link to={`/schedules/${selected}`} className="pb-2 text-sm text-indigo-600 hover:underline">Abrir calendario</Link>}
      </div>

      {!stats ? <p className="text-slate-500">Cargando…</p> : (
        <>
          <div className="grid grid-cols-2 gap-3 md:grid-cols-4">
            <Tile label="Horas programadas" value={fmt(stats.totals.hours)} />
            <Tile label="Turnos" value={stats.totals.shifts} hint={`${stats.totals.nightShifts} nocturnos · ${stats.totals.dayOffs} francos`} />
            <Tile label="Vacantes" value={stats.totals.vacantShifts} hint={`${fmt(stats.totals.vacantHours)} h sin asignar`} warn={stats.totals.vacantShifts > 0} />
            <Tile label="Días sin cobertura" value={stats.totals.uncoveredDays} warn={stats.totals.uncoveredDays > 0} />
          </div>

          <Card>
            <h2 className="mb-3 font-semibold">Personas trabajando por día</h2>
            <Coverage stats={stats} />
          </Card>

          {stats.types.length > 0 && (
            <Card>
              <h2 className="mb-3 font-semibold">Horas por tipo de turno</h2>
              <ul className="space-y-2 text-sm">
                {stats.types.map((t) => (
                  <li key={t.name} className="grid grid-cols-[8rem_1fr_6rem] items-center gap-3">
                    <span className="flex items-center gap-2 truncate"><span className="h-3 w-3 shrink-0 rounded" style={{ backgroundColor: t.color }} />{t.name}</span>
                    <span className="h-3 overflow-hidden rounded bg-slate-100">
                      <span className="block h-full rounded" style={{ width: `${(t.hours / Math.max(stats.totals.hours, 1)) * 100}%`, backgroundColor: t.color }} />
                    </span>
                    <span className="text-right tabular-nums text-slate-600">{fmt(t.hours)} h · {t.shifts}</span>
                  </li>
                ))}
              </ul>
            </Card>
          )}

          <Card className="overflow-x-auto p-0">
            <table className="w-full text-sm">
              <thead className="bg-slate-50 text-left text-xs uppercase tracking-wide text-slate-500">
                <tr>
                  <th className="px-4 py-3">Empleado</th>
                  <th className="px-4 py-3 text-right">Horas</th>
                  <th className="px-4 py-3 text-right">Esperadas</th>
                  <th className="px-4 py-3 text-right">Turnos</th>
                  <th className="px-4 py-3 text-right">Noche</th>
                  <th className="px-4 py-3 text-right">Fin de semana</th>
                  <th className="px-4 py-3 text-right">Francos</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100">
                {stats.employees.map((e) => {
                  const over = e.expectedHours != null && e.hours > e.expectedHours
                  return (
                    <tr key={e.membershipId}>
                      <td className="px-4 py-2">
                        {e.name}
                        {e.floater && <span className="ml-2 rounded bg-violet-50 px-1.5 py-0.5 text-xs text-violet-700 ring-1 ring-violet-200">Franquero</span>}
                        {!e.floater && e.otherBranch && <span className="ml-2 text-xs text-slate-400">({e.otherBranch})</span>}
                      </td>
                      <td className={`px-4 py-2 text-right font-medium tabular-nums ${over ? 'text-amber-700' : ''}`}>{fmt(e.hours)}</td>
                      <td className="px-4 py-2 text-right tabular-nums text-slate-500">{e.expectedHours != null ? fmt(e.expectedHours) : '—'}</td>
                      <td className="px-4 py-2 text-right tabular-nums">{e.shifts}</td>
                      <td className="px-4 py-2 text-right tabular-nums">{e.nightShifts}</td>
                      <td className="px-4 py-2 text-right tabular-nums">{e.weekendShifts}</td>
                      <td className="px-4 py-2 text-right tabular-nums">{e.dayOffs}</td>
                    </tr>
                  )
                })}
              </tbody>
            </table>
            <p className="px-4 py-3 text-xs text-slate-500">
              «Esperadas» = horas semanales pactadas × semanas del mes. Para franqueros se cuentan solo las horas en esta sucursal.
              Las horas trabajadas y extras se suman en la Fase 5.
            </p>
          </Card>
        </>
      )}
    </div>
  )
}

function Tile({ label, value, hint, warn = false }: { label: string; value: number | string; hint?: string; warn?: boolean }) {
  return (
    <Card className={warn ? 'border-amber-200 bg-amber-50/50' : ''}>
      <p className="text-xs text-slate-500">{label}</p>
      <p className={`mt-1 text-2xl font-bold tabular-nums ${warn ? 'text-amber-700' : ''}`}>{value}</p>
      {hint && <p className="text-xs text-slate-500">{hint}</p>}
    </Card>
  )
}

function Coverage({ stats }: { stats: ScheduleStats }) {
  const max = Math.max(1, ...stats.days.map((d) => d.people + d.vacant))
  return (
    <div className="overflow-x-auto">
      <div className="flex h-40 min-w-[36rem] items-end gap-1" role="img"
           aria-label={`Personas por día: ${stats.days.map((d) => `${dayNum(d.date)}: ${d.people}`).join(', ')}`}>
        {stats.days.map((d) => (
          <div key={d.date} className="flex h-full flex-1 flex-col items-center justify-end gap-0.5"
               title={`${weekdayShort(d.date)} ${dayNum(d.date)}: ${d.people} personas, ${fmt(d.hours)} h${d.vacant ? `, ${d.vacant} vacantes` : ''}`}>
            <span className="text-[10px] tabular-nums text-slate-500">{d.people || ''}</span>
            <div className="flex w-full flex-col justify-end" style={{ height: `${((d.people + d.vacant) / max) * 100}%` }}>
              {d.vacant > 0 && <div className="w-full rounded-t border border-dashed border-red-400 bg-red-100" style={{ flex: d.vacant }} />}
              {d.people > 0 && <div className={`w-full bg-indigo-500 ${d.vacant ? '' : 'rounded-t'}`} style={{ flex: d.people }} />}
            </div>
            {d.people + d.vacant === 0 && <div className="h-1 w-full rounded bg-red-300" />}
            <span className={`text-[10px] ${isWeekend(d.date) ? 'font-semibold text-slate-700' : 'text-slate-400'}`}>{dayNum(d.date)}</span>
          </div>
        ))}
      </div>
      <p className="mt-2 flex gap-4 text-xs text-slate-500">
        <span className="flex items-center gap-1"><span className="h-3 w-3 rounded bg-indigo-500" />Asignados</span>
        <span className="flex items-center gap-1"><span className="h-3 w-3 rounded border border-dashed border-red-400 bg-red-100" />Vacantes</span>
        <span className="flex items-center gap-1"><span className="h-1 w-3 rounded bg-red-300" />Sin cobertura</span>
      </p>
    </div>
  )
}
