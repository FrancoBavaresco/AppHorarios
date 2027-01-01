import type { OpeningPlan, OpeningSeason, OpeningWeek, PastOpening } from '../types/branch'
import { parseIso, pad, shortDate, WEEKDAY_HEADERS } from './dates'

/** Horario de apertura: mismas reglas que OpeningPlan en el backend (la temporada más corta gana). */
const dayOfYear = (md: string) => Math.round((Date.UTC(2000, Number(md.slice(0, 2)) - 1, Number(md.slice(3))) - Date.UTC(2000, 0, 1)) / 864e5)
const length = (s: OpeningSeason) => (dayOfYear(s.to) - dayOfYear(s.from) + 366) % 366
const covers = (s: OpeningSeason, md: string) => (s.from > s.to ? md >= s.from || md <= s.to : md >= s.from && md <= s.to)

export function openingOn(plan: OpeningPlan, date: string) {
  const md = date.slice(5)
  let season: OpeningSeason | null = null
  for (const s of plan.seasons) if (covers(s, md) && (!season || length(s) < length(season))) season = s
  const hours = (season?.week ?? plan.week)[(parseIso(date).getDay() + 6) % 7]
  return { hours, season: season?.name ?? null, week: season?.week ?? plan.week }
}

/** Horario de una sucursal en el tiempo: el actual y los anteriores. */
export interface Opening { openingHours?: OpeningPlan | null; openingHistory?: PastOpening[] }

/** Lo que regía ese día (los días pasados conservan el horario con el que se trabajó); null = sin horario definido. */
export function openingAt(o: Opening, date: string) {
  const past = o.openingHistory?.find((p) => p.until >= date)
  const plan = past ? past.plan : o.openingHours
  return plan ? openingOn(plan, date) : null
}

export const hoursLabel = (h: OpeningWeek[number]) => (!h ? 'cerrado' : h.open === h.close ? 'las 24 horas' : `de ${h.open} a ${h.close}`)

/** «todos los días de 09:00 a 21:00» o «lu a sá de 09:00 a 21:00, do cerrado». */
export function weekSummary(week: OpeningWeek): string {
  const parts: string[] = []
  for (let i = 0; i < 7;) {
    let j = i
    while (j < 6 && hoursLabel(week[j + 1]) === hoursLabel(week[i])) j++
    parts.push(`${i === 0 && j === 6 ? 'todos los días' : i === j ? WEEKDAY_HEADERS[i] : `${WEEKDAY_HEADERS[i]} a ${WEEKDAY_HEADERS[j]}`} ${hoursLabel(week[i])}`)
    i = j + 1
  }
  return parts.join(', ')
}

/** Horario del local en esos días: un renglón por temporada que aparece, con sus fechas si hay más de una. */
export function periodSummary(opening: Opening, days: string[]): string {
  const runs: { text: string; from: string; to: string }[] = []
  for (const d of days) {
    const o = openingAt(opening, d)
    const text = o ? `${weekSummary(o.week)}${o.season ? ` (${o.season})` : ''}` : 'sin horario definido'
    const last = runs[runs.length - 1]
    if (last && last.text === text) last.to = d
    else runs.push({ text, from: d, to: d })
  }
  return runs.map((r) => {
    const when = runs.length === 1 ? '' : r.from === r.to ? `${shortDate(r.from)}: ` : `${shortDate(r.from)} al ${shortDate(r.to)}: `
    return when + r.text
  }).join(' · ')
}

export const monthDay = (month: number, day: number) => `${pad(month)}-${pad(day)}`
/** Sin año: febrero llega al 29. */
export const daysInMonth = (month: number) => new Date(2000, month, 0).getDate()
