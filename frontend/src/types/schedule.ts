import type { StaffType } from './employee'
export type ScheduleStatus = 'DRAFT' | 'PUBLISHED'
export type ShiftStatus = 'ACTIVE' | 'MODIFIED' | 'SWAPPED' | 'CANCELLED'

export interface ShiftType {
  id: number
  name: string
  color: string
  defaultStart: string | null
  defaultEnd: string | null
  dayOff: boolean
  active: boolean
  /** Tipo cortado: salida del primer tramo y entrada del segundo. */
  defaultBreakStart: string | null
  defaultBreakEnd: string | null
}

export interface ScheduleSummary {
  id: number
  branchId: number
  branchName: string
  year: number
  month: number
  status: ScheduleStatus
  currentVersion: number
  publishedAt: string | null
}

export interface Shift {
  id: number
  /** null = turno vacante */
  membershipId: number | null
  employeeName: string | null
  workDate: string
  shiftTypeId: number | null
  startTime: string | null
  endTime: string | null
  overnight: boolean
  hours: number
  dayOff: boolean
  status: ShiftStatus
  notes: string | null
  startsAt: string | null
  endsAt: string | null
  /** Horario cortado: salida del primer tramo y entrada del segundo (null = corrido). */
  breakStart: string | null
  breakEnd: string | null
}

export interface PlanEmployee {
  membershipId: number
  firstName: string
  lastName: string
  position: string | null
  weeklyHours: number | null
  active: boolean
  /** Franquero: cubre francos en distintas sucursales. */
  floater: boolean
  /** Sucursal base, si no es la de este calendario. */
  otherBranch: string | null
  staffType?: StaffType
}

/** Turno del mismo empleado en otra sucursal. */
export interface ExternalShift {
  membershipId: number
  workDate: string
  branchName: string
  startTime: string | null
  endTime: string | null
  dayOff: boolean
  breakStart: string | null
  breakEnd: string | null
}

export interface ScheduleDetail {
  schedule: ScheduleSummary
  timeZone: string
  shifts: Shift[]
  employees: PlanEmployee[]
  shiftTypes: ShiftType[]
  elsewhere: ExternalShift[]
  /** Personal que rota sin fila en este calendario: se puede agregar. */
  candidates: PlanEmployee[]
  /** Vacaciones aprobadas de las personas de la planilla que tocan el mes. */
  vacations?: import('./vacation').VacationRange[]
  /** Faltas y licencias confirmadas que tocan el mes. */
  absences?: import('./absence').AbsenceRange[]
  /** Horario de apertura de la sucursal (null = sin definir). */
  openingHours?: import('./branch').OpeningPlan | null
  /** Horarios anteriores, del más viejo al más nuevo. */
  openingHistory?: import('./branch').PastOpening[]
  /** Temporadas y festivos de la empresa que rigen en la sucursal. */
  specialSeasons?: import('./branch').OpeningSeason[]
}

export interface ShiftInput {
  membershipId: number | null
  workDate: string
  shiftTypeId: number | null
  startTime: string | null
  endTime: string | null
  dayOff: boolean
  notes: string | null
  breakStart?: string | null
  breakEnd?: string | null
}

/** Un cambio dentro de un lote: sin shiftId = alta; delete = quitar ese turno; si no, modificarlo. */
export interface BatchItem { shiftId?: number; delete?: boolean; shift?: ShiftInput }
export interface BatchResult { applied: number; skipped: number; skippedReasons: string[] }

export interface CopyResult {
  created: number
  skipped: number
  skippedReasons: string[]
}

export interface VersionSummary {
  versionNumber: number
  publishedAt: string
  publishedBy: string | null
  changeSummary: string | null
}

export type Severity = 'ERROR' | 'WARNING' | 'INFO'

export interface Issue {
  severity: Severity
  code: string
  message: string
  membershipId: number | null
  date: string | null
}

export interface AuditEntry {
  at: string
  action: string
  actorName: string | null
  details: string | null
}

export interface AppNotification {
  id: number
  type: string
  title: string
  body: string | null
  entityType: string | null
  entityId: number | null
  createdAt: string
  read: boolean
}

export interface BranchHistoryEntry extends AuditEntry {
  scheduleId: number | null
  scheduleLabel: string | null
}

export interface EmployeeStats {
  membershipId: number
  name: string
  floater: boolean
  otherBranch: string | null
  hours: number
  shifts: number
  dayOffs: number
  nightShifts: number
  weekendShifts: number
  expectedHours: number | null
}

export interface ScheduleStats {
  schedule: ScheduleSummary
  totals: {
    hours: number
    shifts: number
    dayOffs: number
    nightShifts: number
    vacantShifts: number
    vacantHours: number
    uncoveredDays: number
    employees: number
  }
  employees: EmployeeStats[]
  days: { date: string; people: number; hours: number; vacant: number }[]
  types: { shiftTypeId: number | null; name: string; color: string; shifts: number; hours: number }[]
}

/** Página «Alertas»: alertas del mes de una sucursal (sin calendario ⇒ scheduleId null). */
export interface BranchAlerts {
  branchId: number
  branchName: string
  scheduleId: number | null
  status: 'DRAFT' | 'PUBLISHED' | null
  version: number
  issues: Issue[]
}

export interface MonthAlerts {
  year: number
  month: number
  branches: BranchAlerts[]
}
