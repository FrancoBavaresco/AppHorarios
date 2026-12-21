import type { Dashboard, DashboardPeriod } from '../types/dashboard'
import { api } from './api'

export const dashboardApi = {
  get: (period: DashboardPeriod, branchId: number | null) => {
    const p = new URLSearchParams({ period })
    if (branchId) p.set('branchId', String(branchId))
    return api<Dashboard>(`/dashboard?${p}`)
  },
}
