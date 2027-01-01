import { ApiError } from './api'

/**
 * Panel de soporte: sesión aparte de la de empresa (sessionStorage, se borra al cerrar el navegador) y su propio
 * cliente HTTP, para que nunca se mezcle con el token de una empresa.
 */
const KEY = 'sm.adminToken'

export const adminToken = {
  get: () => sessionStorage.getItem(KEY),
  set: (t: string) => sessionStorage.setItem(KEY, t),
  clear: () => sessionStorage.removeItem(KEY),
}

async function call<T>(path: string, init: RequestInit = {}, auth = true): Promise<T> {
  const headers = new Headers(init.headers)
  if (init.body) headers.set('Content-Type', 'application/json')
  const token = adminToken.get()
  if (auth && token) headers.set('Authorization', `Bearer ${token}`)
  const res = await fetch(`/api/admin${path}`, { ...init, headers })
  if (!res.ok) {
    let detail = 'Ocurrió un error inesperado.'
    try { detail = (await res.json()).detail ?? detail } catch { /* sin cuerpo */ }
    if (res.status === 401 && auth) adminToken.clear()
    throw new ApiError(res.status, detail)
  }
  return res.json()
}

export type AdminLoginStatus = 'SETUP_REQUIRED' | 'ENROLL' | 'CODE_REQUIRED' | 'OK'
export interface AdminLoginResponse {
  status: AdminLoginStatus
  secret: string | null
  otpauthUrl: string | null
  accessToken: string | null
  expiresAt: string | null
}
export interface AdminOverview { companies: number; activeCompanies: number; users: number; activeMemberships: number; mailEnabled: boolean; lastBackupAt: string | null; lastBackupErrorAt: string | null }
export interface CompanyRow {
  id: number; name: string; createdAt: string; timeZone: string; active: boolean; joinEnabled: boolean
  branches: number; employees: number; managers: number; lastActivity: string | null
}
export interface MonthStatus { year: number; month: number; status: 'NONE' | 'DRAFT' | 'PUBLISHED'; version: number | null; publishedAt: string | null }
export interface CompanyDetail {
  company: CompanyRow
  people: { owners: number; managers: number; employees: number; invited: number; inactive: number }
  /** alerts: alertas del mes actual por tipo (solo cantidades). */
  branches: { id: number; name: string; active: boolean; staff: number; current: MonthStatus; next: MonthStatus; alerts?: Record<string, number> }[]
  openInvitations: number
  expiredInvitations: number
  pendingJoinRequests: number
  lockedAccounts: number
  emailNotificationsOff: number
  mailEnabled: boolean
  recentActivity: { action: string; entityType: string; at: string }[]
  findings: { level: 'ERROR' | 'WARNING' | 'INFO'; message: string }[]
}

export interface ActionResult { count: number; message: string }

export const adminApi = {
  login: (email: string, password: string, code?: string, setupCode?: string) =>
    call<AdminLoginResponse>('/auth/login', { method: 'POST', body: JSON.stringify({ email, password, code, setupCode }) }, false),
  me: () => call<{ userId: number; email: string }>('/me'),
  overview: () => call<AdminOverview>('/overview'),
  companies: () => call<CompanyRow[]>('/companies'),
  company: (id: number) => call<CompanyDetail>(`/companies/${id}`),
  // Acciones de soporte: nunca devuelven contraseñas ni enlaces
  unlock: (id: number) => call<ActionResult>(`/companies/${id}/unlock`, { method: 'POST' }),
  resendInvitations: (id: number) => call<ActionResult>(`/companies/${id}/resend-invitations`, { method: 'POST' }),
  passwordReset: (id: number, email: string) =>
    call<ActionResult>(`/companies/${id}/password-reset`, { method: 'POST', body: JSON.stringify({ email }) }),
}
