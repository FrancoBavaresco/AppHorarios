import { useCallback, useEffect, useRef, useState } from 'react'
import DashboardHeader, { rangeLabel } from '../../components/dashboard/DashboardHeader'
import FirstSteps from '../../components/dashboard/FirstSteps'
import EventsTimeline from '../../components/dashboard/EventsTimeline'
import { Skeleton } from '../../components/dashboard/Panel'
import PendingCenter from '../../components/dashboard/PendingCenter'
import PlanningStatus from '../../components/dashboard/PlanningStatus'
import ShortcutCards from '../../components/dashboard/ShortcutCards'
import SummaryCards, { type Section } from '../../components/dashboard/SummaryCards'
import { roleLabel } from '../../components/EmployeeBadges'
import { InfoNote } from '../../components/ui'
import { useAuth } from '../../hooks/useAuth'
import { ApiError } from '../../services/api'
import { dashboardApi } from '../../services/dashboard'
import type { Dashboard, DashboardPeriod } from '../../types/dashboard'

const STORE = 'sm.dashboard'

function stored(): { period: DashboardPeriod; branchId: number | null } {
  try {
    const v = JSON.parse(localStorage.getItem(STORE) ?? '{}')
    return { period: v.period === 'MONTH' ? 'MONTH' : 'WEEK', branchId: typeof v.branchId === 'number' ? v.branchId : null }
  } catch {
    return { period: 'WEEK', branchId: null }
  }
}

/** Alertas que piden hacer algo (las vacaciones y los datos informativos no cuentan). */
const alertCount = (d: Dashboard) => d.events.filter((e) => e.severity !== 'INFO' && e.kind !== 'VACATION' && e.kind !== 'ABSENCE').length

/** Lo primero que conviene mirar: lo que espera respuesta, después los horarios que faltan y por último las alertas. */
function firstSection(d: Dashboard): Section {
  if (d.kpis.pendingTotal > 0) return 'requests'
  if (d.kpis.staffToPlan > d.kpis.staffWithPublished) return 'planning'
  return alertCount(d) > 0 ? 'alerts' : 'planning'
}

/**
 * Inicio del dueño y el encargado: filtros, tres cards (solicitudes, horarios, alertas) que abren su detalle de a uno
 * y cards para ir a las demás pantallas. Todo sale de `GET /api/dashboard` (y las solicitudes, de sus endpoints de siempre).
 */
export default function ManagerPanel() {
  const { me } = useAuth()
  const [{ period, branchId }, setFilters] = useState(stored)
  const [data, setData] = useState<Dashboard | null>(null)
  const [error, setError] = useState<string | null>(null)
  // Se elige sola al abrir; después manda la persona (aprobar la última solicitud no cambia de card)
  const [section, setSection] = useState<Section | null>(null)
  const request = useRef(0)

  const load = useCallback(() => {
    const id = ++request.current
    setError(null)
    dashboardApi.get(period, branchId)
      .then((d) => { if (id !== request.current) return; setData(d); setSection((s) => s ?? firstSection(d)) })
      .catch((e) => {
        if (id !== request.current) return
        // La sucursal guardada ya no existe o se desactivó: volver a todas
        if (e instanceof ApiError && e.status === 404 && branchId != null) setFilters({ period, branchId: null })
        else setError('No se pudo cargar el resumen de la empresa.')
      })
  }, [period, branchId])

  useEffect(() => {
    load()
    localStorage.setItem(STORE, JSON.stringify({ period, branchId }))
  }, [load, period, branchId])

  if (!me) return null
  const current = data && data.range.period === period && data.branchId === branchId ? data : null
  const branchName = data?.branches.find((b) => b.id === branchId)?.name ?? null

  return (
    <div className="space-y-6">
      <DashboardHeader firstName={me.firstName} companyName={me.companyName} roleName={roleLabel(me.role)}
                       period={period} onPeriod={(p) => setFilters({ period: p, branchId })}
                       branchId={branchId} onBranch={(b) => setFilters({ period, branchId: b })}
                       branches={data?.branches ?? []}
                       range={data ? rangeLabel(data.range.period, data.range.from, data.range.to) : null} />

      {error && <InfoNote action="Reintentar" onAction={load}>{error}</InfoNote>}

      {!data ? (!error && <Loading />) : (
        <div className={`space-y-6 transition-opacity ${current ? '' : 'opacity-60'}`} aria-busy={!current}>
          {(data.kpis.activeEmployees + data.kpis.invited === 0 || !data.planning.some((p) => p.months.some((m) => m.status === 'PUBLISHED'))) && (
            <FirstSteps companyId={me.companyId} hasBranch={data.branches.length > 0} />
          )}
          <SummaryCards k={data.kpis} alerts={alertCount(data)} selected={section ?? 'planning'} onSelect={setSection} />
          <div id="home-detail" role="tabpanel" aria-labelledby={`tab-${section ?? 'planning'}`}>
            {section === 'requests' ? <PendingCenter pending={data.pending} branchId={data.branchId} branchName={branchName} onChanged={load} />
              : section === 'alerts' ? <EventsTimeline events={data.events} today={data.range.today} showBranch={data.branchId == null && data.branches.length > 1} />
              : <PlanningStatus k={data.kpis} planning={data.planning} unscheduled={data.unscheduled} />}
          </div>
          <ShortcutCards title="¿Qué querés hacer?" items={[
            { to: '/schedules', icon: 'calendarCheck', title: 'Armar horarios', text: 'Cargá los turnos del mes y publicalos' },
            { to: '/team', icon: 'clock', title: 'Ver quién trabaja', text: 'La planilla publicada, día por día' },
            { to: '/employees', icon: 'users', title: 'Empleados', text: `${data.kpis.activeEmployees} ${data.kpis.activeEmployees === 1 ? 'activo' : 'activos'} · sumá o editá personas` },
            { to: '/templates', icon: 'sun', title: 'Plantillas y festivos', text: 'Turnos tipo, temporadas y días cerrados' },
            { to: '/branches', icon: 'building', title: 'Sucursales', text: 'Apertura, cierre y datos de cada local' },
            { to: '/statistics', icon: 'chart', title: 'Estadísticas', text: `${data.kpis.scheduledHours.toLocaleString('es-AR', { maximumFractionDigits: 1 })} h publicadas ${data.range.period === 'WEEK' ? 'esta semana' : 'este mes'}` },
          ]} />
        </div>
      )}
    </div>
  )
}

function Loading() {
  return (
    <div className="space-y-6" aria-label="Cargando">
      <div className="grid grid-cols-3 gap-2 sm:gap-4">
        {[0, 1, 2].map((i) => <Skeleton key={i} className="h-24 sm:h-36" />)}
      </div>
      <Skeleton className="h-72" />
    </div>
  )
}
