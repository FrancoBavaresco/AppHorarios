import type { BatchItem, Shift, ShiftInput, ShiftType } from '../../types/schedule'

/**
 * Edición de la grilla al estilo planilla: selección rectangular, copiar/pegar y plantillas en varias celdas.
 * Filas = empleados (membershipId) y, al final, la fila de vacantes (null). Columnas = días visibles.
 */
export type Row = number | null
export interface Pos { r: number; c: number }
export interface Selection { anchor: Pos; focus: Pos }

/** Lo que se copia de un turno: todo menos la persona y la fecha. */
export interface Snapshot {
  shiftTypeId: number | null
  startTime: string | null
  endTime: string | null
  breakStart: string | null
  breakEnd: string | null
  dayOff: boolean
  notes: string | null
}

/** Bloque copiado: filas × columnas de celdas, cada una con sus turnos (vacía = sin turnos). from = de quién es cada fila. */
export interface Clip { rows: number; cols: number; cells: Snapshot[][][]; label: string; from?: Row[] }

const CLIP_KEY = 'sm.clipboard'

export const cellKey = (row: Row, date: string) => `${row ?? 'v'}|${date}`

export function bounds(sel: Selection) {
  return {
    r0: Math.min(sel.anchor.r, sel.focus.r), r1: Math.max(sel.anchor.r, sel.focus.r),
    c0: Math.min(sel.anchor.c, sel.focus.c), c1: Math.max(sel.anchor.c, sel.focus.c),
  }
}

export function inSelection(sel: Selection | null, r: number, c: number) {
  if (!sel) return false
  const b = bounds(sel)
  return r >= b.r0 && r <= b.r1 && c >= b.c0 && c <= b.c1
}

/** Turnos por celda (incluye la fila de vacantes con clave 'v'). */
export function shiftsByCell(shifts: Shift[]) {
  const m = new Map<string, Shift[]>()
  for (const s of shifts) {
    const k = cellKey(s.membershipId, s.workDate)
    m.set(k, [...(m.get(k) ?? []), s])
  }
  return m
}

const snap = (s: Shift): Snapshot => ({
  shiftTypeId: s.shiftTypeId, dayOff: s.dayOff, notes: s.notes,
  startTime: s.dayOff ? null : hm(s.startTime), endTime: s.dayOff ? null : hm(s.endTime),
  breakStart: hm(s.breakStart), breakEnd: hm(s.breakEnd),
})
const hm = (t: string | null) => (t ? t.slice(0, 5) : null)

export function copySelection(sel: Selection, rows: Row[], days: string[], byCell: Map<string, Shift[]>, types: Map<number, ShiftType>): Clip {
  const b = bounds(sel)
  const cells: Snapshot[][][] = []
  let count = 0
  for (let r = b.r0; r <= b.r1; r++) {
    const line: Snapshot[][] = []
    for (let c = b.c0; c <= b.c1; c++) {
      const list = (byCell.get(cellKey(rows[r], days[c])) ?? []).map(snap)
      count += list.length
      line.push(list)
    }
    cells.push(line)
  }
  const one = cells.length === 1 && cells[0].length === 1 && cells[0][0].length === 1 ? cells[0][0][0] : null
  const label = one ? describe(one, types) : `${cells.length * cells[0].length} celdas · ${count} turno(s)`
  return { rows: cells.length, cols: cells[0].length, cells, label, from: rows.slice(b.r0, b.r1 + 1) }
}

export function describe(s: Snapshot, types: Map<number, ShiftType>) {
  const t = s.shiftTypeId ? types.get(s.shiftTypeId) : undefined
  if (s.dayOff) return t?.name ?? 'Franco'
  const times = s.breakStart && s.breakEnd ? `${s.startTime}–${s.breakStart} / ${s.breakEnd}–${s.endTime}` : `${s.startTime}–${s.endTime}`
  return t ? `${t.name} ${times}` : times
}

export const saveClip = (clip: Clip | null) => {
  try { if (clip) localStorage.setItem(CLIP_KEY, JSON.stringify(clip)); else localStorage.removeItem(CLIP_KEY) } catch { /* sin almacenamiento */ }
}
export function loadClip(): Clip | null {
  try { return JSON.parse(localStorage.getItem(CLIP_KEY) ?? 'null') } catch { return null }
}

const input = (row: Row, date: string, s: Snapshot): ShiftInput => ({ membershipId: row, workDate: date, ...s })

/** Deja la celda con exactamente estos turnos: reemplaza los que hay, agrega los que faltan y quita los que sobran. */
function setCell(row: Row, date: string, existing: Shift[], wanted: Snapshot[]): BatchItem[] {
  if (row === null) {
    // fila de vacantes: pegar agrega vacantes nuevas (un franco no puede ser vacante)
    return wanted.filter((w) => !w.dayOff).map((w) => ({ shift: input(null, date, w) }))
  }
  const items: BatchItem[] = []
  wanted.forEach((w, i) => items.push(existing[i] ? { shiftId: existing[i].id, shift: input(row, date, w) } : { shift: input(row, date, w) }))
  existing.slice(wanted.length).forEach((s) => items.push({ shiftId: s.id, delete: true }))
  return items
}

/**
 * Pegar: si se copió una sola celda y hay varias seleccionadas, se repite en todas; si no, el bloque se pega
 * desde la esquina superior izquierda de la selección. Las celdas copiadas vacías no borran nada.
 * La observación de una persona es privada: solo se pega en su propia fila.
 */
export function pasteItems(clip: Clip, sel: Selection, rows: Row[], days: string[], byCell: Map<string, Shift[]>): BatchItem[] {
  const b = bounds(sel)
  const fill = clip.rows === 1 && clip.cols === 1
  const r1 = fill ? b.r1 : Math.min(rows.length - 1, b.r0 + clip.rows - 1)
  const c1 = fill ? b.c1 : Math.min(days.length - 1, b.c0 + clip.cols - 1)
  const items: BatchItem[] = []
  for (let r = b.r0; r <= r1; r++) {
    const from = clip.from?.[fill ? 0 : r - b.r0]
    const keepNotes = from === null || (from !== undefined && from === rows[r])
    for (let c = b.c0; c <= c1; c++) {
      const cell = fill ? clip.cells[0][0] : clip.cells[r - b.r0][c - b.c0]
      if (!cell.length) continue
      const src = keepNotes ? cell : cell.map((s) => ({ ...s, notes: null }))
      items.push(...setCell(rows[r], days[c], byCell.get(cellKey(rows[r], days[c])) ?? [], src))
    }
  }
  return items
}

/** Aplica una plantilla (tipo de turno) a todas las celdas seleccionadas, con su horario sugerido. */
export function templateItems(t: ShiftType, sel: Selection, rows: Row[], days: string[], byCell: Map<string, Shift[]>): BatchItem[] {
  const b = bounds(sel)
  const s: Snapshot = { shiftTypeId: t.id, dayOff: t.dayOff, notes: null, startTime: null, endTime: null, breakStart: null, breakEnd: null }
  const items: BatchItem[] = []
  for (let r = b.r0; r <= b.r1; r++) {
    for (let c = b.c0; c <= b.c1; c++) {
      if (rows[r] === null && t.dayOff) continue
      // en la fila de vacantes se agrega; en una persona, la plantilla reemplaza lo que había
      const existing = rows[r] === null ? [] : byCell.get(cellKey(rows[r], days[c])) ?? []
      items.push(...setCell(rows[r], days[c], existing, [s]))
    }
  }
  return items
}

export function deleteItems(sel: Selection, rows: Row[], days: string[], byCell: Map<string, Shift[]>): BatchItem[] {
  const b = bounds(sel)
  const items: BatchItem[] = []
  for (let r = b.r0; r <= b.r1; r++) {
    for (let c = b.c0; c <= b.c1; c++) {
      for (const s of byCell.get(cellKey(rows[r], days[c])) ?? []) items.push({ shiftId: s.id, delete: true })
    }
  }
  return items
}

/** Horas de una plantilla (sin la pausa si es cortada). */
export function templateHours(t: ShiftType): number | null {
  if (t.dayOff || !t.defaultStart || !t.defaultEnd) return null
  const m = (x: string) => Number(x.slice(0, 2)) * 60 + Number(x.slice(3, 5))
  const span = (a: string, b: string) => ((m(b) - m(a)) + 1440) % 1440 || 1440
  let total = span(t.defaultStart, t.defaultEnd)
  if (t.defaultBreakStart && t.defaultBreakEnd) total -= span(t.defaultBreakStart, t.defaultBreakEnd)
  return Math.round(total / 6) / 10
}
