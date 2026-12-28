import type { Absence, AbsenceInput, AbsenceStatus } from '../types/absence'
import { api } from './api'

const post = (path: string, body?: unknown) => api<Absence>(path, { method: 'POST', body: body === undefined ? undefined : JSON.stringify(body) })

export const absencesApi = {
  mine: () => api<Absence[]>('/absences/mine'),
  report: (input: AbsenceInput) => post('/absences/report', input),
  cancel: (id: number) => post(`/absences/${id}/cancel`),
  search: (f: { status?: AbsenceStatus; branchId?: number } = {}) => {
    const p = new URLSearchParams()
    if (f.status) p.set('status', f.status)
    if (f.branchId) p.set('branchId', String(f.branchId))
    return api<Absence[]>(`/absences?${p}`)
  },
  record: (membershipId: number, input: AbsenceInput, freeShifts: boolean) => post('/absences', { membershipId, ...input, freeShifts }),
  update: (id: number, input: AbsenceInput, freeShifts: boolean) =>
    api<Absence>(`/absences/${id}`, { method: 'PUT', body: JSON.stringify({ ...input, freeShifts }) }),
  confirm: (id: number, comment: string, freeShifts: boolean) => post(`/absences/${id}/confirm`, { comment, freeShifts }),
  reject: (id: number, comment: string) => post(`/absences/${id}/reject`, { comment }),
  freeShifts: (id: number) => post(`/absences/${id}/free-shifts`),
}
