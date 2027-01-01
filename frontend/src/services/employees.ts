import type { Role, TokenResponse } from '../types/auth'
import type { CreateEmployeeResponse, Employee, HistoryEntry, InvitationInfo, InvitationLink, WorkData } from '../types/employee'
import { api } from './api'

export interface EmployeeInput {
  firstName: string
  lastName: string
  email?: string
  role: Role
  work: WorkData
  /** Solo en el alta: sucursal base. */
  branchId?: number
}

export const employeesApi = {
  list: (includeInactive = false) => api<Employee[]>(`/employees?includeInactive=${includeInactive}`),
  get: (id: number) => api<Employee>(`/employees/${id}`),
  create: (input: EmployeeInput) =>
    api<CreateEmployeeResponse>('/employees', { method: 'POST', body: JSON.stringify(input) }),
  update: (id: number, input: EmployeeInput) =>
    api<Employee>(`/employees/${id}`, { method: 'PUT', body: JSON.stringify(input) }),
  deactivate: (id: number) => api<Employee>(`/employees/${id}/deactivate`, { method: 'POST' }),
  activate: (id: number) => api<Employee>(`/employees/${id}/activate`, { method: 'POST' }),
  /** Borra los datos personales de alguien dado de baja. No se puede deshacer. */
  erase: (id: number) => api<Employee>(`/employees/${id}/erase`, { method: 'POST' }),
  resendInvitation: (id: number) => api<InvitationLink>(`/employees/${id}/invitation`, { method: 'POST' }),
  /** Corrige el correo de quien todavía no aceptó: anula el enlace anterior y da uno nuevo. */
  changeInvitedEmail: (id: number, email: string) => api<InvitationLink>(`/employees/${id}/email`, { method: 'PUT', body: JSON.stringify({ email }) }),
  history: (id: number) => api<HistoryEntry[]>(`/employees/${id}/history`),
}

export const invitationsApi = {
  info: (token: string) => api<InvitationInfo>(`/invitations/${encodeURIComponent(token)}`),
  accept: (token: string, password: string) =>
    api<TokenResponse>(`/invitations/${encodeURIComponent(token)}/accept`, {
      method: 'POST',
      body: JSON.stringify({ password }),
    }),
}
