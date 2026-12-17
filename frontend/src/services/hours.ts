import type { ClockStatus, CompanyStats, ImportResult, IndividualStats, Overtime, OvertimeInput, OvertimeStatus, WorkRecord, WorkSheet } from '../types/hours'
import { api, download } from './api'

const json = (body: unknown) => JSON.stringify(body)
const qs = (params: Record<string, string | number | undefined | null>) => {
  const p = new URLSearchParams()
  Object.entries(params).forEach(([k, v]) => { if (v !== undefined && v !== null && v !== '') p.set(k, String(v)) })
  return p.toString()
}

export const overtimeApi = {
  mine: () => api<Overtime[]>('/overtime/mine'),
  search: (f: { status?: OvertimeStatus; membershipId?: number; branchId?: number; from?: string; to?: string } = {}) =>
    api<Overtime[]>(`/overtime?${qs(f)}`),
  request: (input: OvertimeInput) => api<Overtime>('/overtime', { method: 'POST', body: json(input) }),
  record: (input: OvertimeInput) => api<Overtime>('/overtime/entries', { method: 'POST', body: json(input) }),
  approve: (id: number, comment: string) => api<Overtime>(`/overtime/${id}/approve`, { method: 'POST', body: json({ comment }) }),
  reject: (id: number, comment: string) => api<Overtime>(`/overtime/${id}/reject`, { method: 'POST', body: json({ comment }) }),
  cancel: (id: number) => api<Overtime>(`/overtime/${id}/cancel`, { method: 'POST' }),
}

export interface WorkRecordInput {
  shiftId?: number
  membershipId?: number
  branchId?: number
  workDate?: string
  startTime?: string
  endTime?: string
  notes?: string
}

export const workRecordsApi = {
  sheet: (from: string, to: string, branchId?: number, membershipId?: number) =>
    api<WorkSheet>(`/work-records?${qs({ from, to, branchId, membershipId })}`),
  mine: (from: string, to: string) => api<WorkSheet>(`/work-records/mine?${qs({ from, to })}`),
  create: (input: WorkRecordInput) => api<WorkRecord>('/work-records', { method: 'POST', body: json(input) }),
  confirm: (shiftIds: number[]) => api<{ created: number; skipped: number }>('/work-records/confirm', { method: 'POST', body: json({ shiftIds }) }),
  update: (id: number, startTime: string, endTime: string, notes: string) =>
    api<WorkRecord>(`/work-records/${id}`, { method: 'PUT', body: json({ startTime, endTime, notes }) }),
  remove: (id: number) => api<void>(`/work-records/${id}`, { method: 'DELETE' }),
  /** CSV de fichajes: email, fecha, entrada, salida[, nota]. */
  importCsv: (content: string) => api<ImportResult>('/work-records/import', { method: 'POST', body: json({ content }) }),
}

export const clockApi = {
  status: () => api<ClockStatus>('/clock'),
  clockIn: () => api<WorkRecord>('/clock/in', { method: 'POST' }),
  clockOut: () => api<WorkRecord>('/clock/out', { method: 'POST' }),
}

export const statisticsApi = {
  me: (year: number, month: number) => api<IndividualStats>(`/statistics/me?${qs({ year, month })}`),
  employee: (id: number, year: number, month: number) => api<IndividualStats>(`/statistics/employees/${id}?${qs({ year, month })}`),
  company: (year: number, month: number, branchId?: number) => api<CompanyStats>(`/statistics/company?${qs({ year, month, branchId })}`),
  exportCompany: (year: number, month: number, branchId?: number) => download(`/statistics/company/export?${qs({ year, month, branchId })}`),
  exportCompanyPdf: (year: number, month: number, branchId?: number) =>
    download(`/statistics/company/export?${qs({ year, month, branchId, format: 'pdf' })}`),
  exportMePdf: (year: number, month: number) => download(`/statistics/me/export?${qs({ year, month })}`),
  exportEmployeePdf: (id: number, year: number, month: number) => download(`/statistics/employees/${id}/export?${qs({ year, month })}`),
}
