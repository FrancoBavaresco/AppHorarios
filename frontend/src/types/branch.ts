export interface Branch {
  id: number
  name: string
  address: string | null
  active: boolean
  /** Empleados activos con esta sucursal como base. */
  employees: number
  /** Personas que tienen que estar a la vez (1 = no avisa si hay una sola). */
  minStaff: number
  /** Horario de apertura y cierre (null = sin definir). */
  openingHours: OpeningPlan | null
  /** Temporadas y festivos de la empresa que rigen acá (se crean en «Plantillas»). */
  specialSeasons: OpeningSeason[]
}

/** Cierre menor o igual que la apertura = al día siguiente (iguales = 24 h). */
export interface OpeningHours { open: string; close: string }
/** Lunes a domingo; null = cerrado. */
export type OpeningWeek = (OpeningHours | null)[]
/** Se repite todos los años, del from al to inclusive (MM-dd; puede pasar de un año al otro). */
export interface OpeningSeason { name: string; from: string; to: string; week: OpeningWeek; /** Solo ese año (el de from); sin él, todos los años. */ year?: number | null }
export interface OpeningPlan { week: OpeningWeek; seasons: OpeningSeason[] }
/** Horario que rigió hasta ese día inclusive (plan null = sin definir). */
/** Lo que rige: sin semana, la sucursal no definió su horario y solo cuentan los cierres. */
export interface EffectivePlan { week: OpeningWeek | null; seasons: OpeningSeason[] }
export interface PastOpening { until: string; plan: EffectivePlan | null }
/** Temporada (un período), festivo (días sueltos, from = to) o cierre (días o períodos sin abrir) de la empresa. branchIds null = todas. */
export interface SpecialHoursInput { name: string; kind: 'SEASON' | 'HOLIDAY' | 'CLOSED'; dates: { from: string; to: string }[]; week: OpeningWeek; branchIds: number[] | null; year: number | null }
export interface SpecialHours extends SpecialHoursInput { id: number }
export interface OpeningTemplate { id: number; name: string; plan: OpeningPlan; summary: string }

export interface BranchInput {
  name: string
  address: string | null
  minStaff?: number
}

export interface BranchAssignment {
  branchId: number
  branchName: string
  startDate: string
  endDate: string | null
}
