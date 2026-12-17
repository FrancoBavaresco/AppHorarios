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
}

export interface ScheduleSummary {
  id: number
  year: number
  month: number
  status: ScheduleStatus
  currentVersion: number
  publishedAt: string | null
}

export interface Shift {
  id: number
  membershipId: number
  employeeName: string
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
}

export interface PlanEmployee {
  membershipId: number
  firstName: string
  lastName: string
  position: string | null
  weeklyHours: number | null
  active: boolean
}

export interface ScheduleDetail {
  schedule: ScheduleSummary
  timeZone: string
  shifts: Shift[]
  employees: PlanEmployee[]
  shiftTypes: ShiftType[]
}

export interface ShiftInput {
  membershipId: number
  workDate: string
  shiftTypeId: number | null
  startTime: string | null
  endTime: string | null
  dayOff: boolean
  notes: string | null
}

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
