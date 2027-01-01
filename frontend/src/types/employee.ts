import type { Role } from './auth'

/** Común, franquero, refuerzo o vendedor a prueba: los tres últimos rotan entre sucursales. */
export type StaffType = 'REGULAR' | 'FLOATER' | 'REINFORCEMENT' | 'TRIAL'

export type EmployeeStatus = 'ACTIVE' | 'INVITED' | 'INACTIVE'

export interface WorkData {
  employeeCode: string | null
  position: string | null
  phone: string | null
  hireDate: string | null
  weeklyHours: number | null
  notes: string | null
  /** Franquero: cubre francos en distintas sucursales (= staffType FLOATER). */
  floater: boolean
  staffType: StaffType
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
  /** Pidió que se borren sus datos. */
  erasureRequestedAt: string | null
  /** Ya se borraron: la ficha queda sin nombre y no se modifica. */
  erased: boolean
}

export interface InvitationLink {
  inviteUrl: string
  /** Además se envió por correo (el servidor tiene el correo configurado). */
  emailed: boolean
  notEmailed: 'MAIL_OFF' | 'OWNER_UNVERIFIED' | 'DAILY_LIMIT' | null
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
  /** Ya hay una cuenta con ese correo: acepta con su contraseña actual, no elige una nueva. */
  existingAccount: boolean
}
