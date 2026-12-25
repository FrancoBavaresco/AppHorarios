import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { employeesApi } from '../../services/employees'
import { schedulesApi } from '../../services/schedules'
import type { ScheduleSummary } from '../../types/schedule'
import { templatesSeen } from '../../utils/firstSteps'
import { Icon } from './icons'
import { Panel } from './Panel'

/**
 * «Primeros pasos» de una empresa nueva: se tildan solos y la tarjeta desaparece con personal cargado y el primer calendario publicado.
 * El inicio la monta solo si le falta alguna de las dos cosas en lo que muestra; acá se confirma con toda la empresa.
 */
export default function FirstSteps({ companyId, hasBranch }: { companyId: number; hasBranch: boolean }) {
  const [data, setData] = useState<{ schedules: ScheduleSummary[]; staff: boolean } | null>(null)
  useEffect(() => {
    Promise.all([schedulesApi.list(), employeesApi.list()])
      .then(([schedules, people]) => setData({ schedules, staff: people.some((p) => p.role === 'EMPLOYEE') }))
      .catch(() => {}) // es una ayuda: si falla, el inicio sigue igual
  }, [])
  if (!data) return null
  const published = data.schedules.some((s) => s.currentVersion > 0)
  if (published && data.staff) return null

  const draft = data.schedules[0]
  const steps: { done: boolean; title: string; text: string; to: string; action: string }[] = [
    { done: hasBranch, title: 'Tu sucursal', text: 'Ya tenés una creada. Podés cambiarle el nombre o agregar otras.', to: '/branches', action: 'Ver sucursales' },
    { done: data.staff, title: 'Invitá a tu personal', text: 'Cargá a cada persona y pasale su enlace para que entre.', to: '/employees/new', action: 'Invitar' },
    { done: !!draft || templatesSeen(companyId), title: 'Revisá las plantillas de turno', text: 'Son los turnos que usás siempre (Mañana, Tarde…). Poneles tus horarios.', to: '/templates', action: 'Ver plantillas' },
    { done: !!draft, title: 'Creá el horario del mes', text: 'Elegí el mes y cargá los turnos tocando las celdas.', to: draft ? `/schedules/${draft.id}` : '/schedules', action: draft ? 'Abrir horario' : 'Crear horario' },
    { done: published, title: 'Publicalo', text: 'Recién ahí tu personal ve sus turnos y recibe el aviso.', to: draft ? `/schedules/${draft.id}` : '/schedules', action: published ? 'Ver horario' : 'Ir a publicar' },
  ]
  const next = steps.findIndex((s) => !s.done)

  return (
    <Panel title="Primeros pasos" subtitle={`${steps.filter((s) => s.done).length} de ${steps.length} listos`}>
      <ol className="divide-y divide-slate-100">
        {steps.map((s, i) => (
          <li key={s.title} aria-current={i === next ? 'step' : undefined} className="flex flex-wrap items-center gap-3 py-3 first:pt-0 last:pb-0">
            <span className={`flex h-7 w-7 shrink-0 items-center justify-center rounded-full text-sm font-semibold ${s.done ? 'bg-emerald-50 text-emerald-700 ring-1 ring-emerald-200' : i === next ? 'bg-indigo-600 text-white' : 'bg-slate-100 text-slate-600'}`}>
              {s.done ? <><Icon name="check" className="h-4 w-4" /><span className="sr-only">Listo</span></> : i + 1}
            </span>
            <div className="min-w-0 flex-1 basis-48">
              <p className={`font-medium ${s.done ? 'text-slate-500' : 'text-slate-900'}`}>{s.title}</p>
              {!s.done && <p className="text-sm text-slate-500">{s.text}</p>}
            </div>
            {i === next
              ? <Link to={s.to} className="rounded-lg bg-indigo-600 px-4 py-2 text-sm font-semibold text-white hover:bg-indigo-500">{s.action}</Link>
              : s.done && <Link to={s.to} className="text-sm font-medium text-indigo-600 hover:underline">{s.action}</Link>}
          </li>
        ))}
      </ol>
    </Panel>
  )
}
