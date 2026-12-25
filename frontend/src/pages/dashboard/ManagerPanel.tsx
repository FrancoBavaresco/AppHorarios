import { useCallback, useEffect, useRef, useState } from 'react'
import DashboardHeader, { rangeLabel } from '../../components/dashboard/DashboardHeader'
import FirstSteps from '../../components/dashboard/FirstSteps'
import EventsTimeline from '../../components/dashboard/EventsTimeline'
import KpiCards from '../../components/dashboard/KpiCards'
import { Skeleton } from '../../components/dashboard/Panel'
import PendingCenter from '../../components/dashboard/PendingCenter'
import PlanningStatus from '../../components/dashboard/PlanningStatus'
import QuickActions from '../../components/dashboard/QuickActions'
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

/**
 * Inicio del dueño y el encargado: contexto y filtros, indicadores, solicitudes pendientes, planificación,
 * eventos y accesos rápidos. Todo sale de `GET /api/dashboard` (y las solicitudes, de sus endpoints de siempre).
 */
export default function ManagerPanel() {
  const { me } = useAuth()
  const [{ period, branchId }, setFilters] = useState(stored)
  const [data, setData] = useState<Dashboard | null>(null)
  const [error, setError] = useState<string | null>(null)
  const request = useRef(0)

  const load = useCallback(() => {
    const id = ++request.current
    setError(null)
    dashboardApi.get(period, branchId)
      .then((d) => { if (id === request.current) setData(d) })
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
          <KpiCards k={data.kpis} period={data.range.period} />
          {/* En pantallas chicas va todo en una columna, en orden de prioridad: solicitudes, planificación, eventos */}
          <div className="flex flex-col gap-6 lg:grid lg:grid-cols-5 lg:items-start">
            <div className="contents lg:col-span-3 lg:block lg:min-w-0 lg:space-y-6">
              <div className="order-1 min-w-0">
                <PendingCenter pending={data.pending} branchId={data.branchId} branchName={branchName} onChanged={load} />
              </div>
              <div className="order-3 min-w-0">
                <EventsTimeline events={data.events} today={data.range.today} showBranch={data.branchId == null && data.branches.length > 1} />
              </div>
            </div>
            <div className="order-2 min-w-0 lg:order-none lg:col-span-2">
              <PlanningStatus k={data.kpis} planning={data.planning} unscheduled={data.unscheduled} />
            </div>
          </div>
          <QuickActions />
        </div>
      )}
    </div>
  )
}

function Loading() {
  return (
    <div className="space-y-6" aria-label="Cargando">
      <div className="grid grid-cols-2 gap-3 lg:grid-cols-4 lg:gap-4">
        {[0, 1, 2, 3].map((i) => <Skeleton key={i} className="h-36" />)}
      </div>
      <div className="grid gap-6 lg:grid-cols-5">
        <Skeleton className="h-72 lg:col-span-3" />
        <Skeleton className="h-72 lg:col-span-2" />
      </div>
    </div>
  )
}
