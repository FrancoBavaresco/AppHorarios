export type AbsenceKind = 'SICK' | 'FAMILY' | 'STUDY' | 'PERSONAL' | 'LEAVE' | 'NO_SHOW'
/** REPORTED: el empleado avisó y falta que el encargado lo confirme. */
export type AbsenceStatus = 'REPORTED' | 'CONFIRMED' | 'REJECTED' | 'CANCELLED'

export const ABSENCE_KINDS: Record<AbsenceKind, string> = {
  SICK: 'Enfermedad', FAMILY: 'Motivo familiar', STUDY: 'Examen o estudio', PERSONAL: 'Trámite o motivo personal', LEAVE: 'Otra licencia', NO_SHOW: 'Faltó sin avisar',
}

export interface Absence {
  id: number
  membershipId: number
  employeeName: string
  branchId: number | null
  branchName: string | null
  kind: AbsenceKind
  startsOn: string
  endsOn: string
  days: number
  status: AbsenceStatus
  note: string | null
  reviewComment: string | null
  reviewedByName: string | null
  createdAt: string
  /** Turnos sin empezar que todavía tiene esos días (solo para el encargado). */
  shiftsInRange: number
}

export interface AbsenceInput { kind: AbsenceKind; startsOn: string; endsOn: string; note: string }

/** Falta o licencia confirmada en la planilla. */
export interface AbsenceRange { membershipId: number; startsOn: string; endsOn: string; kind: AbsenceKind }
