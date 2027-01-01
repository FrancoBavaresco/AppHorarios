import type { EffectivePlan, OpeningPlan, OpeningSeason, OpeningWeek, PastOpening } from '../types/branch'
import { parseIso, pad, shortDate, WEEKDAY_HEADERS } from './dates'

/** Horario de apertura: mismas reglas que OpeningPlan en el backend (un cierre manda; si no, la temporada más corta gana). */
const dayOfYear = (md: string) => Math.round((Date.UTC(2000, Number(md.slice(0, 2)) - 1, Number(md.slice(3))) - Date.UTC(2000, 0, 1)) / 864e5)
const length = (s: OpeningSeason) => (dayOfYear(s.to) - dayOfYear(s.from) + 366) % 366
const closed = (s: OpeningSeason) => s.week.every((h) => !h)
const covers = (s: OpeningSeason, date: string) => {
  if (s.year) return date >= `${s.year}-${s.from}` && date <= `${s.from > s.to ? s.year + 1 : s.year}-${s.to}`
  const md = date.slice(5)
  return s.from > s.to ? md >= s.from || md <= s.to : md >= s.from && md <= s.to
}

export function openingOn(plan: EffectivePlan, date: string) {
  let season: OpeningSeason | null = null
  for (const s of plan.seasons) {
    if (!covers(s, date)) continue
    // Un cierre manda siempre; si no, la más corta
    if (!season || (closed(s) === closed(season) ? length(s) < length(season) : closed(s))) season = s
  }
  const week = season?.week ?? plan.week
  if (!week) return null // sin horario definido y sin cierre ese día
  const hours = week[(parseIso(date).getDay() + 6) % 7]
  return { hours, season: season?.name ?? null, week }
}

/** Horario de una sucursal en el tiempo: el actual y los anteriores. */
export interface Opening { openingHours?: OpeningPlan | null; openingHistory?: PastOpening[]; specialSeasons?: OpeningSeason[] }

/** El horario propio más las temporadas y festivos de la empresa (a igual duración gana lo propio). */
export const withSpecials = (plan: OpeningPlan, specials: OpeningSeason[] = []): OpeningPlan =>
  (specials.length ? { ...plan, seasons: [...plan.seasons, ...specials] } : plan)

/** Lo que regía ese día (los días pasados conservan el horario con el que se trabajó); null = sin horario definido. */
export function openingAt(o: Opening, date: string) {
  const past = o.openingHistory?.find((p) => p.until >= date)
  // Sin horario habitual, de lo cargado en «Plantillas» solo rigen los cierres
  const plan = past ? past.plan : o.openingHours ? withSpecials(o.openingHours, o.specialSeasons)
    : { week: null, seasons: (o.specialSeasons ?? []).filter(closed) }
  return plan ? openingOn(plan, date) : null
}

export const hoursLabel = (h: OpeningWeek[number]) => (!h ? 'cerrado' : h.open === h.close ? 'las 24 horas' : `de ${h.open} a ${h.close}`)

/** «todos los días de 09:00 a 21:00» o «lu a sá de 09:00 a 21:00, do cerrado». */
export function weekSummary(week: OpeningWeek): string {
  if (week.every((h) => !h)) return 'cerrado'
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
  const runs: { text: string; day: string; from: string; to: string }[] = []
  for (const d of days) {
    const o = openingAt(opening, d)
    const text = o ? `${weekSummary(o.week)}${o.season ? ` (${o.season})` : ''}` : 'sin horario definido'
    const last = runs[runs.length - 1]
    if (last && last.text === text) last.to = d
    else runs.push({ text, day: o ? `${hoursLabel(o.hours)}${o.season ? ` (${o.season})` : ''}` : text, from: d, to: d })
  }
  return runs.map((r) => {
    const when = runs.length === 1 ? '' : r.from === r.to ? `${shortDate(r.from)}: ` : `${shortDate(r.from)} al ${shortDate(r.to)}: `
    return when + (runs.length > 1 && r.from === r.to ? r.day : r.text)
  }).join(' · ')
}

const mdLabel = (md: string) => `${md.slice(3)}/${md.slice(0, 2)}`
/** «24/12 y 31/12» o «21/12 al 20/03». */
export const datesLabel = (dates: { from: string; to: string }[]) =>
  dates.map((d) => (d.from === d.to ? mdLabel(d.from) : `${mdLabel(d.from)} al ${mdLabel(d.to)}`)).join(', ').replace(/, ([^,]*)$/, ' y $1')

export const monthDay = (month: number, day: number) => `${pad(month)}-${pad(day)}`
/** Sin año: febrero llega al 29. */
export const daysInMonth = (month: number) => new Date(2000, month, 0).getDate()
