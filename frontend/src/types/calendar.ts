import type { StaffType } from './employee'
import type { ShiftStatus, ShiftType } from './schedule'

/** Turno visto desde el calendario personal o de compañeros (RF-05). */
export interface CalendarShift {
  id: number
  scheduleId: number
  branchId: number
  branchName: string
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
  /** Solo las propias (o todas para encargados). */
  notes: string | null
  mine: boolean
  /** Publicado, futuro y sin cambios previos: se puede ofrecer en un intercambio. */
  swappable: boolean
  breakStart: string | null
  breakEnd: string | null
  /** Último cambio después de publicar (modificación o intercambio). */
  modifiedAt: string | null
}

export interface CalendarPerson {
  membershipId: number
  name: string
  branchId: number | null
  branchName: string | null
  floater: boolean
  me: boolean
  staffType?: StaffType
}

export interface CalendarView {
  from: string
  to: string
  timeZone: string
  people: CalendarPerson[]
  shifts: CalendarShift[]
  shiftTypes: ShiftType[]
  branches: { id: number; name: string }[]
  /** Sucursal mostrada (null = todas las que se pueden ver). */
  branchId: number | null
}

export type SwapStatus = 'PENDING_PEER' | 'PEER_REJECTED' | 'PENDING_MANAGER' | 'APPROVED' | 'MANAGER_REJECTED' | 'CANCELLED' | 'INVALIDATED'

export interface SwapShift {
  id: number
  scheduleId: number
  branchName: string
  workDate: string
  startTime: string | null
  endTime: string | null
  overnight: boolean
  dayOff: boolean
  shiftTypeName: string | null
  shiftTypeColor: string | null
  breakStart: string | null
  breakEnd: string | null
}

export interface Swap {
  id: number
  status: SwapStatus
  requesterId: number
  requesterName: string
  targetId: number
  targetName: string
  requesterShift: SwapShift
  targetShift: SwapShift
  message: string | null
  createdAt: string
  peerRespondedAt: string | null
  managerRespondedAt: string | null
  managerName: string | null
  managerComment: string | null
  canAccept: boolean
  canCancel: boolean
  canDecide: boolean
}
