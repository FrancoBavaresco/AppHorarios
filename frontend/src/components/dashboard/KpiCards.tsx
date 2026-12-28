import type { ReactNode } from 'react'
import type { DashboardKpis, DashboardPeriod } from '../../types/dashboard'
import { Card } from '../ui'
import { Icon, type IconName } from './icons'
import { StatusPill, type Tone } from './Panel'

function Kpi({ icon, label, value, hint, status }: {
  icon: IconName; label: string; value: ReactNode; hint: ReactNode; status?: { tone: Tone; text: string }
}) {
  return (
    <Card className="!p-3.5 sm:!p-4">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <span className="flex h-8 w-8 items-center justify-center rounded-lg bg-indigo-50 text-indigo-600"><Icon name={icon} className="h-4.5 w-4.5" /></span>
        {status && <StatusPill tone={status.tone}>{status.text}</StatusPill>}
      </div>
      <p className="mt-3 text-sm font-medium text-slate-600">{label}</p>
      <p className="mt-0.5 text-2xl font-bold tabular-nums text-slate-900 sm:text-3xl">{value}</p>
      <p className="mt-1 text-xs text-slate-500">{hint}</p>
    </Card>
  )
}

const hours = (h: number) => h.toLocaleString('es-AR', { maximumFractionDigits: 1 })

/** Los cuatro indicadores principales, con los datos del período y la sucursal elegidos. */
export default function KpiCards({ k, period }: { k: DashboardKpis; period: DashboardPeriod }) {
  const pct = k.staffToPlan ? Math.round((k.staffWithPublished / k.staffToPlan) * 100) : null
  const missing = k.staffToPlan - k.staffWithPublished
  const inPeriod = period === 'WEEK' ? 'esta semana' : 'este mes'

  const planStatus: { tone: Tone; text: string } | undefined = pct == null ? undefined
    : missing === 0 ? { tone: 'good', text: 'Completo' }
    : k.staffWithDraftOnly > 0 ? { tone: 'warn', text: `${k.staffWithDraftOnly} en borrador` }
    : { tone: 'warn', text: `Faltan ${missing}` }

  return (
    <div className="grid grid-cols-2 gap-3 lg:grid-cols-4 lg:gap-4">
      <Kpi icon="users" label="Empleados activos" value={k.activeEmployees}
           hint={[k.invited ? `${k.invited} ${k.invited === 1 ? 'invitación' : 'invitaciones'} sin aceptar` : null,
                  `${k.managers} ${k.managers === 1 ? 'dueño o encargado' : 'dueños o encargados'}`].filter(Boolean).join(' · ')} />
      <Kpi icon="calendarCheck" label="Horarios publicados" value={pct == null ? '—' : `${pct}%`}
           hint={pct == null ? 'No hay personal para planificar' : `${k.staffWithPublished} de ${k.staffToPlan} con turnos publicados ${inPeriod}`}
           status={planStatus} />
      <Kpi icon="clock" label="Horas programadas" value={<>{hours(k.scheduledHours)}<span className="ml-1 text-base font-semibold text-slate-500">h</span></>}
           hint={`Turnos publicados ${inPeriod}`}
           status={k.draftHours > 0 ? { tone: 'neutral', text: `+${hours(k.draftHours)} h en borrador` } : undefined} />
      <Kpi icon="inbox" label="Solicitudes pendientes" value={k.pendingTotal}
           hint="Ausencias, vacaciones, intercambios, horas extras e invitaciones"
           status={k.pendingTotal > 0 ? { tone: 'warn', text: 'Para revisar' } : { tone: 'good', text: 'Al día' }} />
    </div>
  )
}
