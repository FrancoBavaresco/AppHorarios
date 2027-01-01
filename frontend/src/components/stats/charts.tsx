import { Bar, BarChart, CartesianGrid, Line, LineChart, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts'
import type { MonthPoint } from '../../types/hours'
import { useTheme } from '../../utils/theme'

/** Primeras tres posiciones de la paleta categórica validada (orden fijo, nunca rotado). */
export const SERIES = [
  { key: 'scheduledHours', name: 'Programadas', color: '#257de0' },
  { key: 'workedHours', name: 'Registradas', color: '#f47230' },
  { key: 'overtimeHours', name: 'Extras', color: '#00b894' },
] as const

/** Ejes, grilla y tooltip según el modo claro u oscuro (las series no cambian de color). */
function useChrome() {
  const dark = useTheme() === 'dark'
  const c = dark
    ? { axis: '#74747c', grid: '#2f2f33', cursor: '#424248', hover: '#26262a', tick: '#d4d4d8', surface: '#1c1c1e', border: '#2f2f33', text: '#f4f4f5' }
    : { axis: '#94a3b8', grid: '#f1f5f9', cursor: '#cbd5e1', hover: '#f8fafc', tick: '#334155', surface: '#ffffff', border: '#e2e8f0', text: '#0f172a' }
  return {
    ...c,
    axis: { stroke: c.axis, fontSize: 12, tickLine: false },
    tooltipProps: {
      formatter: (v: number | string) => [`${v} h`],
      contentStyle: { borderRadius: 8, borderColor: c.border, backgroundColor: c.surface, color: c.text, fontSize: 12 },
      labelStyle: { color: c.text, fontWeight: 600 },
    },
  }
}
/** Leyenda propia: respeta el orden fijo de las series (la de Recharts las ordena alfabéticamente). */
export function SeriesLegend() {
  return (
    <ul className="flex flex-wrap gap-x-4 gap-y-1 text-xs text-slate-600">
      {SERIES.map((s) => (
        <li key={s.key} className="flex items-center gap-1.5">
          <span className="h-2 w-2 rounded-full" style={{ backgroundColor: s.color }} aria-hidden="true" />{s.name}
        </li>
      ))}
    </ul>
  )
}

/** Evolución mensual (últimos 6 meses): tres series en un solo eje de horas. */
export function TrendChart({ data }: { data: MonthPoint[] }) {
  const { axis, tooltipProps, grid, cursor, surface } = useChrome()
  return (
    <figure className="space-y-2">
      <SeriesLegend />
      <div className="h-64" role="img" aria-label="Horas programadas, registradas y extras de los últimos seis meses">
        <ResponsiveContainer width="100%" height="100%">
          <LineChart data={data} margin={{ top: 8, right: 16, bottom: 0, left: -8 }}>
            <CartesianGrid stroke={grid} vertical={false} />
            <XAxis dataKey="label" {...axis} axisLine={false} />
            <YAxis {...axis} axisLine={false} unit=" h" width={56} />
            <Tooltip {...tooltipProps} cursor={{ stroke: cursor }} formatter={(v, n) => [`${v} h`, n]} />
            {SERIES.map((s) => (
              <Line key={s.key} type="linear" dataKey={s.key} name={s.name} stroke={s.color} strokeWidth={2}
                    dot={{ r: 4, strokeWidth: 2, stroke: surface, fill: s.color }} activeDot={{ r: 6, stroke: surface, strokeWidth: 2 }} />
            ))}
          </LineChart>
        </ResponsiveContainer>
      </div>
      <details className="text-sm">
        <summary className="cursor-pointer text-xs text-slate-600 max-sm:py-3.5">Ver como tabla</summary>
        <table className="mt-2 w-full text-left text-xs">
          <thead className="text-slate-500"><tr><th className="py-1">Mes</th>{SERIES.map((s) => <th key={s.key} className="py-1 text-right">{s.name}</th>)}</tr></thead>
          <tbody>{data.map((p) => (
            <tr key={p.label} className="border-t border-slate-100"><td className="py-1">{p.label}</td>
              {SERIES.map((s) => <td key={s.key} className="py-1 text-right tabular-nums">{p[s.key]} h</td>)}</tr>
          ))}</tbody>
        </table>
      </details>
    </figure>
  )
}

export interface ComparisonRow { name: string; scheduledHours: number; workedHours: number; overtimeHours: number }

/** Comparación entre empleados: barras horizontales agrupadas (programadas, registradas, extras). */
export function ComparisonChart({ rows }: { rows: ComparisonRow[] }) {
  const { axis, tooltipProps, grid, hover, tick } = useChrome()
  const height = Math.max(160, rows.length * 56 + 48)
  return (
    <div className="space-y-2">
      <SeriesLegend />
      <div style={{ height }} role="img" aria-label="Comparación de horas por empleado; el detalle está en la tabla de empleados">
      <ResponsiveContainer width="100%" height="100%">
        <BarChart data={rows} layout="vertical" barGap={2} barCategoryGap="24%" margin={{ top: 0, right: 16, bottom: 0, left: 0 }}>
          <CartesianGrid stroke={grid} horizontal={false} />
          <XAxis type="number" {...axis} axisLine={false} unit=" h" />
          <YAxis type="category" dataKey="name" {...axis} axisLine={false} width={120} tick={{ fill: tick, fontSize: 12 }} />
          <Tooltip {...tooltipProps} cursor={{ fill: hover }} formatter={(v, n) => [`${v} h`, n]} />
          {SERIES.map((s) => (
            <Bar key={s.key} dataKey={s.key} name={s.name} fill={s.color} radius={[0, 4, 4, 0]} maxBarSize={12} />
          ))}
        </BarChart>
      </ResponsiveContainer>
      </div>
    </div>
  )
}

/** Barras simples en HTML (una serie): distribución de turnos por tipo, con la muestra del color del tipo. */
export function TypeBars({ items }: { items: { name: string; color: string; shifts: number; hours: number }[] }) {
  const max = Math.max(1, ...items.map((i) => i.shifts))
  if (items.length === 0) return <p className="text-sm text-slate-500">Sin turnos publicados en el período.</p>
  return (
    <ul className="space-y-2 text-sm">
      {items.map((i) => (
        <li key={i.name} className="grid grid-cols-[8rem_1fr_auto] items-center gap-3" title={`${i.name}: ${i.shifts} turnos, ${i.hours} h`}>
          <span className="flex items-center gap-2 truncate">
            <span className="h-2.5 w-2.5 shrink-0 rounded-full" style={{ backgroundColor: i.color }} aria-hidden="true" />{i.name}
          </span>
          <span className="h-3 rounded-r bg-slate-100">
            <span className="block h-3 rounded-r" style={{ width: `${(i.shifts / max) * 100}%`, backgroundColor: SERIES[0].color }} />
          </span>
          <span className="tabular-nums text-slate-600">{i.shifts} · {i.hours} h</span>
        </li>
      ))}
    </ul>
  )
}
