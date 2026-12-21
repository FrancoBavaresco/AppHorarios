/** Utilidades de fechas "YYYY-MM-DD" sin conversiones de zona horaria. */

export const pad = (n: number) => String(n).padStart(2, '0')

export const isoDate = (y: number, m: number, d: number) => `${y}-${pad(m)}-${pad(d)}`

export function parseIso(iso: string): Date {
  const [y, m, d] = iso.split('-').map(Number)
  return new Date(y, m - 1, d)
}

export const toIso = (d: Date) => isoDate(d.getFullYear(), d.getMonth() + 1, d.getDate())

export const addDays = (iso: string, n: number) => {
  const d = parseIso(iso)
  d.setDate(d.getDate() + n)
  return toIso(d)
}

export function daysOfMonth(year: number, month: number): string[] {
  const count = new Date(year, month, 0).getDate()
  return Array.from({ length: count }, (_, i) => isoDate(year, month, i + 1))
}

/** Lunes de la semana que contiene la fecha. */
export function mondayOf(iso: string): string {
  const d = parseIso(iso)
  const dow = (d.getDay() + 6) % 7 // 0 = lunes
  return addDays(iso, -dow)
}

const MONTHS = ['enero', 'febrero', 'marzo', 'abril', 'mayo', 'junio', 'julio', 'agosto', 'septiembre', 'octubre', 'noviembre', 'diciembre']
const WEEKDAYS = ['lu', 'ma', 'mi', 'ju', 'vi', 'sá', 'do']

export const monthName = (m: number) => MONTHS[m - 1]
export const monthLabel = (y: number, m: number) => `${MONTHS[m - 1][0].toUpperCase()}${MONTHS[m - 1].slice(1)} ${y}`
const WEEKDAYS_LONG = ['lunes', 'martes', 'miércoles', 'jueves', 'viernes', 'sábado', 'domingo']
/** «el jueves 7 de enero» (con el año si no es el actual). */
export function dayPhrase(iso: string) {
  const d = parseIso(iso)
  const year = d.getFullYear() !== new Date().getFullYear() ? ` de ${d.getFullYear()}` : ''
  return `el ${WEEKDAYS_LONG[(d.getDay() + 6) % 7]} ${d.getDate()} de ${MONTHS[d.getMonth()]}${year}`
}
/** Año y mes de una fecha ISO. */
export const ymOf = (iso: string) => ({ year: Number(iso.slice(0, 4)), month: Number(iso.slice(5, 7)) })
export const weekdayShort = (iso: string) => WEEKDAYS[(parseIso(iso).getDay() + 6) % 7]
export const isWeekend = (iso: string) => [0, 6].includes(parseIso(iso).getDay())
export const dayNum = (iso: string) => Number(iso.slice(8))
export const shortDate = (iso: string) => `${iso.slice(8)}/${iso.slice(5, 7)}`

/** "06:00:00" → "06:00" */
export const hhmm = (t: string | null) => (t ? t.slice(0, 5) : '')

/** «06:00–14:00» o, en un horario cortado, «09:00–13:00 / 17:00–21:00». overnight agrega la marca (+1). */
export function timeRange(s: { startTime: string | null; endTime: string | null; breakStart?: string | null; breakEnd?: string | null; overnight?: boolean }, mark = ' (+1)') {
  const tail = s.overnight ? mark : ''
  return s.breakStart && s.breakEnd
    ? `${hhmm(s.startTime)}–${hhmm(s.breakStart)} / ${hhmm(s.breakEnd)}–${hhmm(s.endTime)}${tail}`
    : `${hhmm(s.startTime)}–${hhmm(s.endTime)}${tail}`
}

/** Hoy en la zona horaria del navegador. */
export const todayIso = () => toIso(new Date())

export const lastDayOfMonth = (y: number, m: number) => isoDate(y, m, new Date(y, m, 0).getDate())

/** Mes anterior o siguiente: { year, month } */
export function shiftMonth(year: number, month: number, delta: number) {
  const d = new Date(year, month - 1 + delta, 1)
  return { year: d.getFullYear(), month: d.getMonth() + 1 }
}

/** Semanas (lunes a domingo) que cubren el mes; los días de otros meses quedan incluidos. */
export function weeksOfMonth(year: number, month: number): string[][] {
  const first = mondayOf(isoDate(year, month, 1))
  const last = lastDayOfMonth(year, month)
  const weeks: string[][] = []
  for (let w = first; w <= last; w = addDays(w, 7)) weeks.push(Array.from({ length: 7 }, (_, i) => addDays(w, i)))
  return weeks
}

export const WEEKDAY_HEADERS = ['lu', 'ma', 'mi', 'ju', 'vi', 'sá', 'do']
