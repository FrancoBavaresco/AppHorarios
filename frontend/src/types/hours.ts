export type OvertimeStatus = 'PENDING' | 'APPROVED' | 'REJECTED' | 'CANCELLED'

/** RF-07: horas extras pedidas por el empleado o cargadas por el encargado. */
export interface Overtime {
  id: number
  membershipId: number
  employeeName: string
  branchId: number | null
  branchName: string | null
  workDate: string
  startTime: string
  endTime: string
  overnight: boolean
  hours: number
  reason: string | null
  status: OvertimeStatus
  source: 'EMPLOYEE_REQUEST' | 'MANAGER_ENTRY'
  createdByName: string | null
  createdAt: string
  reviewedByName: string | null
  reviewedAt: string | null
  reviewComment: string | null
  canCancel: boolean
  canReview: boolean
}

export interface OvertimeInput {
  membershipId?: number
  branchId?: number
  workDate: string
  startTime: string
  endTime: string
  reason: string
}

export interface WorkRecord {
  id: number
  shiftId: number | null
  membershipId: number
  employeeName: string
  branchId: number | null
  branchName: string | null
  workDate: string
  startTime: string
  endTime: string
  overnight: boolean
  hours: number
  notes: string | null
  recordedByName: string | null
  createdAt: string
}

export interface SheetRow {
  shiftId: number
  membershipId: number
  employeeName: string
  branchId: number
  branchName: string
  workDate: string
  startTime: string
  endTime: string
  overnight: boolean
  scheduledHours: number
  record: WorkRecord | null
}

export interface WorkSheet {
  from: string
  to: string
  rows: SheetRow[]
  extra: WorkRecord[]
  totals: { scheduledHours: number; workedHours: number; shifts: number; recorded: number; pending: number }
}

/** RF-08: resumen de horas. Programadas = calendarios publicados; trabajadas = registradas a mano. */
export interface StatsSummary {
  scheduledHours: number
  scheduledHoursToDate: number
  workedHours: number
  overtimeHours: number
  differenceHours: number
  shifts: number
  scheduledDays: number
  workedDays: number
  daysOff: number
  unrecordedShifts: number
}

export interface MonthPoint { year: number; month: number; label: string; scheduledHours: number; workedHours: number; overtimeHours: number }

export interface IndividualStats {
  membershipId: number
  name: string
  branchName: string | null
  floater: boolean
  year: number
  month: number
  periodLabel: string
  today: string
  expectedHours: number | null
  pendingOvertimeHours: number
  summary: StatsSummary
  days: { date: string; branchName: string | null; label: string; dayOff: boolean; scheduledHours: number; workedHours: number; overtimeHours: number }[]
  trend: MonthPoint[]
}

export interface CompanyStats {
  year: number
  month: number
  periodLabel: string
  branchId: number | null
  branchName: string | null
  today: string
  totals: StatsSummary
  employeeCount: number
  pendingOvertime: number
  employees: { membershipId: number; name: string; branchName: string | null; floater: boolean; active: boolean; expectedHours: number | null; summary: StatsSummary }[]
  types: { name: string; color: string; shifts: number; hours: number }[]
  branches: { branchId: number; name: string; scheduledHours: number; workedHours: number; overtimeHours: number; shifts: number; daysOff: number }[]
  trend: MonthPoint[]
}
