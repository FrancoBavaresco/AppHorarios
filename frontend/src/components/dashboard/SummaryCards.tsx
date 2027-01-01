import type { DashboardKpis } from '../../types/dashboard'
import { Icon, type IconName } from './icons'

export type Section = 'requests' | 'planning' | 'alerts'

/** Las tres preguntas del día, una por card: al tocar una se abre su detalle debajo (de a uno, para no mostrar todo junto). */
export default function SummaryCards({ k, alerts, selected, onSelect }: {
  k: DashboardKpis; alerts: number; selected: Section; onSelect: (s: Section) => void
}) {
  const missing = k.staffToPlan - k.staffWithPublished
  const cards: { key: Section; icon: IconName; label: string; value: string | number; hint: string; attention: boolean }[] = [
    { key: 'requests', icon: 'inbox', label: 'Solicitudes', value: k.pendingTotal, attention: k.pendingTotal > 0,
      hint: k.pendingTotal === 0 ? 'Nada espera tu respuesta' : k.pendingTotal === 1 ? 'Espera tu respuesta' : 'Esperan tu respuesta' },
    { key: 'planning', icon: 'calendarCheck', label: 'Horarios', value: k.staffToPlan ? `${k.staffWithPublished}/${k.staffToPlan}` : '—', attention: missing > 0,
      hint: !k.staffToPlan ? 'No hay personal para planificar' : missing === 0 ? 'Todos tienen su horario publicado'
        : missing === 1 ? 'A 1 persona le falta horario' : `A ${missing} personas les falta horario` },
    { key: 'alerts', icon: 'alert', label: 'Alertas', value: alerts, attention: alerts > 0,
      hint: alerts === 0 ? 'Todo en orden' : 'Para revisar en los turnos' },
  ]
  return (
    <div role="tablist" aria-label="Resumen" className="grid grid-cols-3 gap-2 sm:gap-4">
      {cards.map((c) => {
        const active = c.key === selected
        return (
          <button key={c.key} type="button" role="tab" id={`tab-${c.key}`} aria-selected={active} aria-controls="home-detail" onClick={() => onSelect(c.key)}
                  className={`rounded-xl border bg-surface p-3 text-left shadow-sm sm:p-5 ${active ? 'border-indigo-600 ring-1 ring-indigo-600' : 'border-slate-200 hover:border-indigo-300'}`}>
            <span className="flex items-center gap-2 text-sm font-medium text-slate-700">
              <Icon name={c.icon} className="h-5 w-5 text-indigo-600 max-sm:hidden" />{c.label}
            </span>
            <span className="mt-1 flex items-center gap-2 text-2xl font-bold tabular-nums text-slate-900 sm:mt-2 sm:text-4xl">
              {c.value}
              {c.attention
                ? <span aria-hidden className="h-2.5 w-2.5 rounded-full bg-amber-500" />
                : <Icon name="check" className="h-5 w-5 text-emerald-600" />}
            </span>
            <span className="mt-1 block text-sm text-slate-600 max-sm:sr-only">{c.hint}</span>
          </button>
        )
      })}
    </div>
  )
}
