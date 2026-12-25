import type { StatsSummary } from '../types/hours'

/** Sin horas cargadas y con turnos ya ocurridos no hay diferencia que mostrar: falta registrarlos, no se deben horas. */
export const notRecorded = (s: StatsSummary) => s.workedHours === 0 && s.unrecordedShifts > 0

/** Ámbar solo si falta tiempo de verdad: con turnos sin registrar la resta todavía no es definitiva. */
export const differenceTone = (s: StatsSummary) =>
  s.differenceHours > 0 ? 'text-sky-700' : s.differenceHours < 0 && !s.unrecordedShifts ? 'text-amber-700' : 'text-slate-500'
