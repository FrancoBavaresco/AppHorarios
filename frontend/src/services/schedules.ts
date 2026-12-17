import type {
  AppNotification, AuditEntry, CopyResult, Issue, ScheduleDetail, ScheduleSummary, Shift, ShiftInput, ShiftType, VersionSummary,
} from '../types/schedule'
import { api } from './api'

const json = (body: unknown) => JSON.stringify(body)

export const schedulesApi = {
  list: () => api<ScheduleSummary[]>('/schedules'),
  get: (id: number) => api<ScheduleDetail>(`/schedules/${id}`),
  create: (year: number, month: number, copyPreviousMonth: boolean) =>
    api<{ schedule: ScheduleSummary; copied: CopyResult | null }>('/schedules', {
      method: 'POST', body: json({ year, month, copyPreviousMonth }),
    }),
  createShift: (id: number, input: ShiftInput) => api<Shift>(`/schedules/${id}/shifts`, { method: 'POST', body: json(input) }),
  updateShift: (id: number, shiftId: number, input: ShiftInput) =>
    api<Shift>(`/schedules/${id}/shifts/${shiftId}`, { method: 'PUT', body: json(input) }),
  deleteShift: (id: number, shiftId: number) => api<void>(`/schedules/${id}/shifts/${shiftId}`, { method: 'DELETE' }),
  copy: (id: number, sourceFrom: string, sourceTo: string, targetFrom: string) =>
    api<CopyResult>(`/schedules/${id}/copy`, { method: 'POST', body: json({ sourceFrom, sourceTo, targetFrom }) }),
  publish: (id: number, summary: string) =>
    api<VersionSummary>(`/schedules/${id}/publish`, { method: 'POST', body: json({ summary }) }),
  issues: (id: number) => api<Issue[]>(`/schedules/${id}/issues`),
  versions: (id: number) => api<VersionSummary[]>(`/schedules/${id}/versions`),
  version: (id: number, n: number) => api<{ version: VersionSummary; shifts: Shift[] }>(`/schedules/${id}/versions/${n}`),
  changes: (id: number) => api<AuditEntry[]>(`/schedules/${id}/changes`),
}

export interface ShiftTypeInput {
  name: string
  color: string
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
  list: () => api<AppNotification[]>('/notifications'),
  unreadCount: () => api<{ count: number }>('/notifications/unread-count'),
  markRead: (id: number) => api<void>(`/notifications/${id}/read`, { method: 'POST' }),
  markAllRead: () => api<void>('/notifications/read-all', { method: 'POST' }),
}
