import type { Branch, BranchAssignment, BranchInput, OpeningPlan, OpeningTemplate, SpecialHours, SpecialHoursInput } from '../types/branch'
import { api } from './api'

const json = (body: unknown) => JSON.stringify(body)

export const branchesApi = {
  list: () => api<Branch[]>('/branches'),
  get: (id: number) => api<Branch>(`/branches/${id}`),
  create: (input: BranchInput) => api<Branch>('/branches', { method: 'POST', body: json(input) }),
  update: (id: number, input: BranchInput) => api<Branch>(`/branches/${id}`, { method: 'PUT', body: json(input) }),
  setActive: (id: number, active: boolean) => api<Branch>(`/branches/${id}/${active ? 'activate' : 'deactivate'}`, { method: 'POST' }),
  /** El mismo horario de apertura en una o varias sucursales (null = quitarlo). */
  setOpeningHours: (branchIds: number[], plan: OpeningPlan | null) =>
    api<Branch[]>('/branches/opening-hours', { method: 'PUT', body: json({ branchIds, plan }) }),
  specialHours: () => api<SpecialHours[]>('/special-hours'),
  saveSpecialHours: (id: number | null, input: SpecialHoursInput) =>
    api<SpecialHours>(`/special-hours${id ? `/${id}` : ''}`, { method: id ? 'PUT' : 'POST', body: json(input) }),
  deleteSpecialHours: (id: number) => api<void>(`/special-hours/${id}`, { method: 'DELETE' }),
  openingTemplates: () => api<OpeningTemplate[]>('/opening-templates'),
  saveOpeningTemplate: (id: number | null, name: string, plan: OpeningPlan, branchIds: number[] = []) =>
    api<OpeningTemplate>(`/opening-templates${id ? `/${id}` : ''}`, { method: id ? 'PUT' : 'POST', body: json({ name, plan, branchIds }) }),
  deleteOpeningTemplate: (id: number) => api<void>(`/opening-templates/${id}`, { method: 'DELETE' }),
  /** Historial de sucursales de un empleado (rotaciones). */
  assignments: (membershipId: number) => api<BranchAssignment[]>(`/employees/${membershipId}/branches`),
  transfer: (membershipId: number, branchId: number, startDate: string) =>
    api<unknown>(`/employees/${membershipId}/transfer`, { method: 'POST', body: json({ branchId, startDate }) }),
  /** Cancela el traslado que no empezó (o el que se cargó para hoy). */
  cancelTransfer: (membershipId: number) => api<unknown>(`/employees/${membershipId}/transfer`, { method: 'DELETE' }),
}
