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
export const weekdayShort = (iso: string) => WEEKDAYS[(parseIso(iso).getDay() + 6) % 7]
export const isWeekend = (iso: string) => [0, 6].includes(parseIso(iso).getDay())
export const dayNum = (iso: string) => Number(iso.slice(8))
export const shortDate = (iso: string) => `${iso.slice(8)}/${iso.slice(5, 7)}`

/** "06:00:00" → "06:00" */
export const hhmm = (t: string | null) => (t ? t.slice(0, 5) : '')
