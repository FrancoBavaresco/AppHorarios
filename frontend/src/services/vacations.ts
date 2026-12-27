import type { BranchCapacity, PeriodInput, Vacation, VacationBoard, VacationPeriod, VacationStatus } from '../types/vacation'
import { api } from './api'

const json = (body: unknown) => JSON.stringify(body)

export const vacationsApi = {
  board: () => api<VacationBoard>('/vacations/board'),
  mine: () => api<Vacation[]>('/vacations/mine'),
  request: (periodId: number, startsOn: string, endsOn: string, note: string) =>
    api<Vacation>('/vacations', { method: 'POST', body: json({ periodId, startsOn, endsOn, note }) }),
  cancel: (id: number) => api<Vacation>(`/vacations/${id}/cancel`, { method: 'POST' }),
  search: (f: { status?: VacationStatus; branchId?: number } = {}) => {
    const p = new URLSearchParams()
    if (f.status) p.set('status', f.status)
    if (f.branchId) p.set('branchId', String(f.branchId))
    return api<Vacation[]>(`/vacations?${p}`)
  },
  approve: (id: number, comment: string, freeShifts: boolean) =>
    api<Vacation>(`/vacations/${id}/approve`, { method: 'POST', body: json({ comment, freeShifts }) }),
  freeShifts: (id: number) => api<Vacation>(`/vacations/${id}/free-shifts`, { method: 'POST' }),
  reject: (id: number, comment: string) => api<Vacation>(`/vacations/${id}/reject`, { method: 'POST', body: json({ comment }) }),
  periods: () => api<VacationPeriod[]>('/vacations/periods'),
  createPeriod: (input: PeriodInput) => api<VacationPeriod>('/vacations/periods', { method: 'POST', body: json(input) }),
  updatePeriod: (id: number, input: PeriodInput) => api<VacationPeriod>(`/vacations/periods/${id}`, { method: 'PUT', body: json(input) }),
  setPeriodOpen: (id: number, open: boolean) => api<VacationPeriod>(`/vacations/periods/${id}/${open ? 'open' : 'close'}`, { method: 'POST' }),
  capacity: () => api<BranchCapacity[]>('/vacations/capacity'),
  setCapacity: (branchId: number, maxOnVacation: number) =>
    api<BranchCapacity>(`/vacations/capacity/${branchId}`, { method: 'PUT', body: json({ maxOnVacation }) }),
}
