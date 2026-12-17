import type { Branch, BranchAssignment, BranchInput } from '../types/branch'
import { api } from './api'

const json = (body: unknown) => JSON.stringify(body)

export const branchesApi = {
  list: () => api<Branch[]>('/branches'),
  get: (id: number) => api<Branch>(`/branches/${id}`),
  create: (input: BranchInput) => api<Branch>('/branches', { method: 'POST', body: json(input) }),
  update: (id: number, input: BranchInput) => api<Branch>(`/branches/${id}`, { method: 'PUT', body: json(input) }),
  setActive: (id: number, active: boolean) => api<Branch>(`/branches/${id}/${active ? 'activate' : 'deactivate'}`, { method: 'POST' }),
  /** Historial de sucursales de un empleado (rotaciones). */
  assignments: (membershipId: number) => api<BranchAssignment[]>(`/employees/${membershipId}/branches`),
  transfer: (membershipId: number, branchId: number, startDate: string) =>
    api<unknown>(`/employees/${membershipId}/transfer`, { method: 'POST', body: json({ branchId, startDate }) }),
}
