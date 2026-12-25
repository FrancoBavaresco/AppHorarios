import type { CalendarView, Swap } from '../types/calendar'
import { api } from './api'

export interface CalendarQuery {
  from: string
  to: string
  branchId?: number
  membershipId?: number
  mine?: boolean
  /** Sin sucursal elegida, el servidor usa la propia (o la primera que se puede ver) y la informa en branchId. */
  ownBranch?: boolean
}

export const calendarApi = {
  view: (q: CalendarQuery) => {
    const p = new URLSearchParams({ from: q.from, to: q.to })
    if (q.branchId) p.set('branchId', String(q.branchId))
    if (q.membershipId) p.set('membershipId', String(q.membershipId))
    if (q.mine) p.set('mine', 'true')
    if (q.ownBranch) p.set('ownBranch', 'true')
    return api<CalendarView>(`/calendar?${p}`)
  },
  /** Próximo (desde la fecha) y último día con turno propio publicado. */
  around: (date: string) => api<{ next: string | null; previous: string | null }>(`/calendar/mine/around?date=${date}`),
}

const json = (body: unknown) => JSON.stringify(body)

export const swapsApi = {
  mine: () => api<Swap[]>('/swaps/mine'),
  all: (pending = false) => api<Swap[]>(`/swaps?pending=${pending}`),
  request: (requesterShiftId: number, targetShiftId: number, message: string) =>
    api<Swap>('/swaps', { method: 'POST', body: json({ requesterShiftId, targetShiftId, message }) }),
  accept: (id: number) => api<Swap>(`/swaps/${id}/accept`, { method: 'POST' }),
  reject: (id: number) => api<Swap>(`/swaps/${id}/reject`, { method: 'POST' }),
  cancel: (id: number) => api<Swap>(`/swaps/${id}/cancel`, { method: 'POST' }),
  approve: (id: number, comment: string) => api<Swap>(`/swaps/${id}/approve`, { method: 'POST', body: json({ comment }) }),
  decline: (id: number, comment: string) => api<Swap>(`/swaps/${id}/decline`, { method: 'POST', body: json({ comment }) }),
}
