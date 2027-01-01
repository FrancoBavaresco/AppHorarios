import type { Role, TokenResponse } from '../types/auth'
import type { Employee } from '../types/employee'
import { api } from './api'

export interface JoinInfo {
  companyName: string
  googleEnabled: boolean
}

/** PENDING: espera que un encargado la apruebe. MEMBER: ya pertenecía, trae la sesión. */
export interface JoinResult {
  status: 'PENDING' | 'MEMBER'
  companyName: string
  email: string
  token: TokenResponse | null
}

export interface JoinLink {
  url: string
  enabled: boolean
}

export interface JoinRequestItem {
  id: number
  firstName: string
  lastName: string
  email: string
  via: 'GOOGLE' | 'PASSWORD'
  createdAt: string
}

export interface PasswordJoinInput {
  firstName: string
  lastName: string
  email: string
  password: string
}

/** Público: unirse a una empresa con su link. */
export const joinApi = {
  info: (code: string) => api<JoinInfo>(`/join/${encodeURIComponent(code)}`),
  withPassword: (code: string, input: PasswordJoinInput) =>
    api<JoinResult>(`/join/${encodeURIComponent(code)}`, { method: 'POST', body: JSON.stringify(input) }),
  withGoogle: (code: string, credential: string, password?: string) =>
    api<JoinResult>(`/join/${encodeURIComponent(code)}/google`, { method: 'POST', body: JSON.stringify({ credential, password }) }),
}

/** Encargado: el link de la empresa y las solicitudes pendientes. */
export const joinAdminApi = {
  link: () => api<JoinLink>('/join-link'),
  setEnabled: (enabled: boolean) => api<JoinLink>('/join-link', { method: 'PUT', body: JSON.stringify({ enabled }) }),
  regenerate: () => api<JoinLink>('/join-link/regenerate', { method: 'POST' }),
  pending: () => api<JoinRequestItem[]>('/join-requests'),
  approve: (id: number, input: { role: Role; branchId?: number; weeklyHours?: number }) =>
    api<Employee>(`/join-requests/${id}/approve`, { method: 'POST', body: JSON.stringify(input) }),
  rejectAll: () => api<void>('/join-requests/reject-all', { method: 'POST' }),
  reject: (id: number) => api<void>(`/join-requests/${id}/reject`, { method: 'POST' }),
}
