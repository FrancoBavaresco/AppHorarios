import { useEffect, useState } from 'react'
import { api } from '../services/api'

interface Holiday { date: string; name: string }

/** Feriados por año, pedidos una sola vez por sesión (son iguales para todas las pantallas). */
const byYear = new Map<number, Promise<Holiday[]>>()

function year(y: number): Promise<Holiday[]> {
  let p = byYear.get(y)
  if (!p) {
    p = api<Holiday[]>(`/holidays?from=${y}-01-01&to=${y}-12-31`).catch(() => {
      byYear.delete(y) // sin feriados no se rompe nada: se reintenta la próxima vez
      return []
    })
    byYear.set(y, p)
  }
  return p
}

/** Feriados nacionales entre dos fechas ISO (incluidas): fecha → nombre. Solo para resaltar días. */
export function useHolidays(from?: string, to?: string): Map<string, string> {
  const [map, setMap] = useState<Map<string, string>>(new Map())
  useEffect(() => {
    if (!from || !to) return
    let alive = true
    const first = Number(from.slice(0, 4)), last = Number(to.slice(0, 4))
    const years = Array.from({ length: Math.max(0, last - first) + 1 }, (_, i) => first + i)
    Promise.all(years.map(year)).then((lists) => {
      if (!alive) return
      const m = new Map<string, string>()
      lists.flat().filter((h) => h.date >= from && h.date <= to).forEach((h) => m.set(h.date, h.name))
      setMap(m)
    })
    return () => { alive = false }
  }, [from, to])
  return map
}
