/** OWNER: dueño de la empresa (todo lo del encargado y además administra encargados). */
export type Role = 'OWNER' | 'MANAGER' | 'EMPLOYEE'

/** Dueño o encargado: tiene las funciones de administración. */
export const manages = (r: Role | null | undefined) => r === 'OWNER' || r === 'MANAGER'

export interface CompanyOption {
  companyId: number
  name: string
  role: Role
}

export interface Me {
  userId: number
  email: string
  firstName: string
  lastName: string
  companyId: number
  companyName: string
  role: Role
  companies: CompanyOption[]
  /** Falta confirmar el correo. */
  verifyEmail: boolean
}

export interface TokenResponse {
  accessToken: string
  expiresAt: string
  me: Me
}

export interface Company {
  id: number
  name: string
  legalName: string | null
  timeZone: string
  contactEmail: string | null
  phone: string | null
  address: string | null
}
