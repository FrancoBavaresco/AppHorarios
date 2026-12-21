export type VacationStatus = 'PENDING' | 'APPROVED' | 'REJECTED' | 'CANCELLED'

export interface VacationPeriod {
  id: number
  branchId: number | null
  branchName: string | null
  name: string
  startsOn: string
  endsOn: string
  minDays: number | null
  maxDays: number | null
  active: boolean
}

export interface PeriodInput {
  branchId: number | null
  name: string
  startsOn: string
  endsOn: string
  minDays: number | null
  maxDays: number | null
}

export interface Vacation {
  id: number
  membershipId: number
  employeeName: string
  branchId: number
  branchName: string
  periodId: number
  periodName: string
  startsOn: string
  endsOn: string
  days: number
  status: VacationStatus
  note: string | null
  reviewComment: string | null
  reviewedByName: string | null
  reviewedAt: string | null
  createdAt: string
  /** Turnos que la persona ya tiene esos días (solo lo ve el encargado). */
  shiftsInRange: number
}

/** Días ocupados en la sucursal (sin nombres). */
export interface Occupied {
  startsOn: string
  endsOn: string
  status: VacationStatus
  mine: boolean
}

export interface VacationBoard {
  branchId: number | null
  branchName: string | null
  maxOnVacation: number
  periods: VacationPeriod[]
  occupied: Occupied[]
}

export interface BranchCapacity {
  branchId: number
  branchName: string
  maxOnVacation: number
}

export interface VacationRange {
  membershipId: number
  startsOn: string
  endsOn: string
}
