/** Inicio del dueño y el encargado (`GET /api/dashboard`). */
export type DashboardPeriod = 'WEEK' | 'MONTH'
export type EventSeverity = 'ERROR' | 'WARNING' | 'INFO'

export interface DashboardKpis {
  activeEmployees: number
  managers: number
  invited: number
  /** Personal que necesita horario en el período (comunes + quien rota y ya tiene turnos). */
  staffToPlan: number
  staffWithPublished: number
  staffWithDraftOnly: number
  scheduledHours: number
  draftHours: number
  pendingTotal: number
}

export interface DashboardPending {
  /** Avisos de ausencia sin confirmar. */
  absences: number
  swaps: number
  vacations: number
  overtime: number
  invitations: number
  joinRequests: number
}

export interface MonthStatus {
  year: number
  month: number
  scheduleId: number | null
  status: 'DRAFT' | 'PUBLISHED' | null
}

export interface BranchPlan {
  branchId: number
  name: string
  staff: number
  withPublished: number
  withDraftOnly: number
  scheduledHours: number
  months: MonthStatus[]
}

export interface DashboardPerson {
  membershipId: number
  name: string
  branchName: string | null
  draftOnly: boolean
}

export interface DashboardEvent {
  /** Código de alerta de planificación (VACANT_SHIFT, WEEKLY_HOURS…) o VACATION, ABSENCE, UNPUBLISHED, NO_SCHEDULE, PROFILE_INCOMPLETE. */
  kind: string
  severity: EventSeverity
  date: string | null
  endDate: string | null
  message: string
  branchId: number | null
  branchName: string | null
  scheduleId: number | null
}

export interface Dashboard {
  range: { period: DashboardPeriod; from: string; to: string; today: string }
  branches: { id: number; name: string }[]
  branchId: number | null
  kpis: DashboardKpis
  pending: DashboardPending
  planning: BranchPlan[]
  unscheduled: DashboardPerson[]
  events: DashboardEvent[]
}
