import type { Role } from './auth'

export type EmployeeStatus = 'ACTIVE' | 'INVITED' | 'INACTIVE'

export interface WorkData {
  employeeCode: string | null
  position: string | null
  phone: string | null
  hireDate: string | null
  weeklyHours: number | null
  notes: string | null
  /** Franquero: cubre francos en distintas sucursales. */
  floater: boolean
}

export interface Employee extends WorkData {
  id: number
  userId: number
  email: string
  firstName: string
  lastName: string
  role: Role
  status: EmployeeStatus
  createdAt: string
  namesEditable: boolean
  branchId: number | null
  branchName: string | null
}

export interface InvitationLink {
  inviteUrl: string
  /** Además se envió por correo (el servidor tiene el correo configurado). */
  emailed: boolean
  expiresAt: string
}

export interface CreateEmployeeResponse {
  employee: Employee
  invitation: InvitationLink | null
}

export interface HistoryEntry {
  at: string
  action: string
  actorName: string | null
  details: string | null
}

export interface InvitationInfo {
  companyName: string
  email: string
  firstName: string
  lastName: string
}
