import type {
  AppNotification, AuditEntry, BatchItem, BatchResult, BranchHistoryEntry, ScheduleStats, CopyResult, Issue, ScheduleDetail, ScheduleSummary, Shift, ShiftInput, ShiftType, VersionSummary, MonthAlerts,
} from '../types/schedule'
import { api, download } from './api'

const json = (body: unknown) => JSON.stringify(body)

export const schedulesApi = {
  /** Página «Alertas»: alertas del mes por sucursal. */
  alerts: (year: number, month: number) => api<MonthAlerts>(`/alerts?year=${year}&month=${month}`),
  list: (branchId?: number) => api<ScheduleSummary[]>(`/schedules${branchId ? `?branchId=${branchId}` : ''}`),
  get: (id: number) => api<ScheduleDetail>(`/schedules/${id}`),
  create: (branchId: number, year: number, month: number, copyPreviousMonth: boolean) =>
    api<{ schedule: ScheduleSummary; copied: CopyResult | null }>('/schedules', {
      method: 'POST', body: json({ branchId, year, month, copyPreviousMonth }),
    }),
  createShift: (id: number, input: ShiftInput) => api<Shift>(`/schedules/${id}/shifts`, { method: 'POST', body: json(input) }),
  updateShift: (id: number, shiftId: number, input: ShiftInput) =>
    api<Shift>(`/schedules/${id}/shifts/${shiftId}`, { method: 'PUT', body: json(input) }),
  deleteShift: (id: number, shiftId: number) => api<void>(`/schedules/${id}/shifts/${shiftId}`, { method: 'DELETE' }),
  /** Varios cambios de una vez (pegar, plantillas en varias celdas, borrar una selección). */
  batch: (id: number, items: BatchItem[]) => api<BatchResult>(`/schedules/${id}/shifts/batch`, { method: 'POST', body: json({ items }) }),
  copy: (id: number, sourceFrom: string, sourceTo: string, targetFrom: string, sourceBranchId?: number) =>
    api<CopyResult>(`/schedules/${id}/copy`, { method: 'POST', body: json({ sourceFrom, sourceTo, targetFrom, sourceBranchId }) }),
  publish: (id: number, summary: string) =>
    api<VersionSummary>(`/schedules/${id}/publish`, { method: 'POST', body: json({ summary }) }),
  issues: (id: number) => api<Issue[]>(`/schedules/${id}/issues`),
  versions: (id: number) => api<VersionSummary[]>(`/schedules/${id}/versions`),
  version: (id: number, n: number) => api<{ version: VersionSummary; shifts: Shift[] }>(`/schedules/${id}/versions/${n}`),
  changes: (id: number) => api<AuditEntry[]>(`/schedules/${id}/changes`),
  stats: (id: number) => api<ScheduleStats>(`/schedules/${id}/stats`),
  /** Descarga el Excel del calendario. */
  exportExcel: (id: number) => download(`/schedules/${id}/export`),
  exportPdf: (id: number) => download(`/schedules/${id}/export?format=pdf`),
  branchHistory: (branchId: number, limit: number) => api<BranchHistoryEntry[]>(`/schedules/branch-history?branchId=${branchId}&limit=${limit}`),
}

export interface ShiftTypeInput {
  name: string
  color: string
  defaultBreakStart?: string | null
  defaultBreakEnd?: string | null
  defaultStart: string | null
  defaultEnd: string | null
  dayOff: boolean
  active?: boolean
}

export const shiftTypesApi = {
  list: () => api<ShiftType[]>('/shift-types'),
  create: (input: ShiftTypeInput) => api<ShiftType>('/shift-types', { method: 'POST', body: json(input) }),
  update: (id: number, input: ShiftTypeInput) => api<ShiftType>(`/shift-types/${id}`, { method: 'PUT', body: json(input) }),
}

export const notificationsApi = {
  /** Avisos por correo: preferencia propia y si el servidor tiene el correo configurado. */
  preferences: () => api<{ emailNotifications: boolean; mailEnabled: boolean }>('/notifications/preferences'),
  setEmail: (emailNotifications: boolean) =>
    api<{ emailNotifications: boolean; mailEnabled: boolean }>('/notifications/preferences', { method: 'PUT', body: JSON.stringify({ emailNotifications }) }),
  list: () => api<AppNotification[]>('/notifications'),
  unreadCount: () => api<{ count: number }>('/notifications/unread-count'),
  markRead: (id: number) => api<void>(`/notifications/${id}/read`, { method: 'POST' }),
  markAllRead: () => api<void>('/notifications/read-all', { method: 'POST' }),
}
