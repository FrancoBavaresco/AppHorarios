import { memo, useEffect, useLayoutEffect, useMemo, useRef } from 'react'
import type React from 'react'
import { ABSENCE_KINDS, type AbsenceRange } from '../../types/absence'
import type { VacationRange } from '../../types/vacation'
import type { ExternalShift, Issue, PlanEmployee, Shift, ShiftType } from '../../types/schedule'
import { StaffTag } from '../ui'
import { bounds, cellKey, shiftsByCell, type Row, type Selection } from './gridEditing'
import { changeTooltip, removedKey, type ChangeIndex } from './shiftChanges'
import { issueKind } from './issueKinds'
import { hoursLabel, openingAt, type Opening } from '../../utils/openingHours'
import { useHolidays } from '../../hooks/useHolidays'
import { dayNum, hhmm, timeRange, isWeekend, todayIso, weekdayShort } from '../../utils/dates'

interface Props {
  days: string[]
  employees: PlanEmployee[]
  shifts: Shift[]
  shiftTypes: ShiftType[]
  issues: Issue[]
  editable: boolean
  /** Turnos de estas personas en otras sucursales. */
  elsewhere?: ExternalShift[]
  /** membershipId null = nueva vacante */
  onCellClick?: (membershipId: number | null, date: string) => void
  onShiftClick?: (shift: Shift) => void
  /** Edición tipo planilla (editor de calendarios): selección, copiado y apertura del editor. */
  editing?: GridEditing
  /** Cambios después de publicar: esquinita en el turno y rastro de los quitados. */
  changes?: ChangeIndex
  /** Vacaciones aprobadas: el día se pinta y no se le asignan turnos. */
  vacations?: VacationRange[]
  /** Faltas y licencias confirmadas. */
  absences?: AbsenceRange[]
  /** Horario de apertura: se ve al pasar por el día y marca los días cerrados. */
  opening?: Opening
}

export interface GridEditing {
  selection: Selection | null
  /** Celdas copiadas (se marcan con borde punteado). */
  copied: Set<string>
  onPointer: (row: Row, date: string, opts: { extend: boolean; shift?: Shift }) => void
  onOpen: (row: Row, date: string, shift?: Shift, addNew?: boolean) => void
}

const FALLBACK = '#64748b'
const NONE: never[] = [] // siempre la misma lista vacía: una nueva en cada dibujo anularía la memorización

/** Acciones de la grilla con identidad estable. */
interface Actions {
  pointer: GridEditing['onPointer']
  open: GridEditing['onOpen']
  cellClick: (membershipId: number | null, date: string) => void
  shiftClick: (shift: Shift) => void
}

function groupBy<T>(list: T[], key: (x: T) => string): Map<string, T[]> {
  const m = new Map<string, T[]>()
  for (const x of list) {
    const k = key(x)
    const prev = m.get(k)
    if (prev) prev.push(x)
    else m.set(k, [x])
  }
  return m
}

/** Qué columnas de una fila están seleccionadas y dónde está el cursor (-1 = en ninguna). */
function rowSelection(sel: Selection | null, r: number) {
  const b = sel && bounds(sel)
  const inside = !!b && r >= b.r0 && r <= b.r1
  return { selFrom: inside ? b.c0 : -1, selTo: inside ? b.c1 : -1, cursor: sel?.focus.r === r ? sel.focus.c : -1 }
}

const dayBg = (holidays: Map<string, string>, closed: Set<string>, d: string) => (closed.has(d) ? 'bg-slate-200' : holidays.has(d) ? 'bg-emerald-50' : isWeekend(d) ? 'bg-slate-50' : '')

/** Clases y eventos de una celda en modo edición (selección, cursor y celdas copiadas). act null = solo lectura. */
function cellProps(act: Actions | null, row: Row, d: string, base: string, selected: boolean, cursor: boolean, copied?: Set<string>) {
  if (!act) return { className: base }
  const isCopied = !!copied?.has(cellKey(row, d))
  return {
    className: `${selected ? base.replace(/ bg-\S+/g, '') + ' bg-indigo-50' : base} cursor-pointer select-none scroll-ml-24 sm:scroll-ml-36 scroll-mt-14 scroll-mb-44 sm:scroll-mb-32 ${cursor ? 'outline outline-2 -outline-offset-2 outline-indigo-600' : isCopied ? 'outline-dashed outline-2 -outline-offset-2 outline-indigo-400' : ''}`,
    'aria-selected': selected,
    'data-cell': cellKey(row, d),
    onClick: (ev: React.MouseEvent) => act.pointer(row, d, { extend: ev.shiftKey }),
    onDoubleClick: () => act.open(row, d),
  }
}

function chipEvents(editing: boolean, act: Actions, row: Row, d: string, s: Shift) {
  return editing ? {
    onClick: (ev: React.MouseEvent) => { ev.stopPropagation(); act.pointer(row, d, { extend: ev.shiftKey, shift: s }) },
    onDoubleClick: (ev: React.MouseEvent) => { ev.stopPropagation(); act.open(row, d, s) },
  } : { onClick: () => act.shiftClick(s) }
}

/** Grilla empleados × días con cobertura diaria y total de horas del período visible. */
export default function ScheduleGrid({ days, employees, shifts, shiftTypes, issues, editable, elsewhere = NONE, onCellClick, onShiftClick, editing, changes, vacations = NONE, absences = NONE, opening: branchOpening }: Props) {
  const types = useMemo(() => new Map(shiftTypes.map((t) => [t.id, t])), [shiftTypes])
  const cells = useMemo(() => shiftsByCell(shifts), [shifts])
  const external = useMemo(() => groupBy(elsewhere, (x) => `${x.membershipId}|${x.workDate}`), [elsewhere])
  const issueAt = useMemo(() => groupBy(issues.filter((i) => i.membershipId != null && i.date), (i) => `${i.membershipId}|${i.date}`), [issues])
  // Cobertura por día y horas por persona, en una sola pasada
  const { coverage, hours, anyVacant } = useMemo(() => {
    const present = new Map<string, Set<number>>(days.map((d) => [d, new Set()]))
    const byPerson = new Map<number, number>()
    let vacant = false
    for (const s of shifts) {
      if (s.membershipId == null) { vacant = true; continue }
      const day = present.get(s.workDate)
      if (!day) continue
      if (!s.dayOff) day.add(s.membershipId)
      byPerson.set(s.membershipId, (byPerson.get(s.membershipId) ?? 0) + s.hours)
    }
    return { coverage: days.map((d) => present.get(d)!.size), hours: byPerson, anyVacant: vacant }
  }, [shifts, days])
  const showVacants = editable || anyVacant
  const sel = editing?.selection ?? null
  const vacantRow = rowSelection(sel, employees.length)
  // Las filas reciben siempre las mismas funciones (que llaman a la última versión): así, al mover la selección
  // solo se redibujan las filas que cambian y no toda la planilla
  const latest = useRef({ editing, onCellClick, onShiftClick })
  useLayoutEffect(() => { latest.current = { editing, onCellClick, onShiftClick } })
  const act = useMemo<Actions>(() => ({
    pointer: (row, date, opts) => latest.current.editing?.onPointer(row, date, opts),
    open: (row, date, shift, addNew) => latest.current.editing?.onOpen(row, date, shift, addNew),
    cellClick: (row, date) => latest.current.onCellClick?.(row, date),
    shiftClick: (shift) => latest.current.onShiftClick?.(shift),
  }), [])
  const opening = useMemo(() => days.map((d) => (branchOpening ? openingAt(branchOpening, d) : null)), [branchOpening, days])
  const closed = useMemo(() => new Set(days.filter((_, i) => opening[i] && !opening[i].hours)), [opening, days])
  const holidays = useHolidays(days[0], days[days.length - 1])

  // Arranca desplazada hasta hoy (la columna de nombres queda fija a la izquierda); recargar datos no la mueve
  const box = useRef<HTMLDivElement>(null)
  const firstDay = days[0], lastDay = days[days.length - 1]
  useEffect(() => {
    const el = box.current
    if (!el) return
    const th = el.querySelector<HTMLElement>(`th[data-day="${todayIso()}"]`)
    const names = el.querySelector<HTMLElement>('th')
    el.scrollLeft = th ? Math.max(0, th.offsetLeft - (names?.offsetWidth ?? 0) - 8) : 0
  }, [firstDay, lastDay])

  return (
    // Se desplaza por dentro: así los días y los nombres quedan siempre a la vista. En el editor deja lugar a la barra de abajo.
    // relative: contiene los textos ocultos (sr-only) de los días; sin eso ensanchan toda la página
    <div ref={box} className={`relative isolate min-h-48 overflow-auto rounded-xl border border-slate-200 bg-surface ${editing ? 'max-h-[calc(100svh-12rem)]' : 'max-h-[calc(100svh-5rem)]'}`}>
      <table className="w-full border-separate border-spacing-0 text-xs">
        <thead>
          <tr>
            <th scope="col" className="sticky left-0 top-0 z-30 w-24 min-w-24 sm:min-w-36 border-b border-r border-white/15 bg-weekhead px-2 py-2 text-left font-semibold sm:px-3 text-weekhead-text">
              Empleado
            </th>
            {days.map((d, i) => {
              const open = opening[i]
              const isToday = d === todayIso()
              const holiday = holidays.get(d)
              return (
                <th key={d} scope="col" data-day={d} aria-current={isToday ? 'date' : undefined} title={[holiday && `Feriado: ${holiday}`, open && `Local ${open.hours ? `abierto ${hoursLabel(open.hours)}` : 'cerrado'}${open.season ? ` (${open.season})` : ''}`].filter(Boolean).join('\n') || undefined}
                    className={`sticky top-0 z-20 min-w-12 border-b sm:min-w-14 border-slate-200 px-1 py-1 text-center font-medium ${isToday ? 'bg-surface text-indigo-600 font-bold' : holiday ? 'bg-emerald-100 text-emerald-800' : isWeekend(d) ? 'bg-weekhead-weekend text-weekhead-text' : 'bg-weekhead text-weekhead-text'} ${holiday ? 'border-t-4 border-t-emerald-500' : ''}`}>
                  <div className={`uppercase ${isToday ? 'text-indigo-600' : holiday ? 'text-emerald-700' : 'opacity-75'}`}>{isToday ? 'hoy' : weekdayShort(d)}</div>
                  {holiday && <span className="sr-only">Feriado: {holiday}</span>}
                  <div className="text-sm">{dayNum(d)}</div>
                  {closed.has(d) && <div className="text-[10px] font-semibold leading-tight">Cerrado</div>}
                </th>
              )
            })}
            <th scope="col" className="sticky top-0 z-20 border-b border-l border-white/15 bg-weekhead px-2 text-right font-semibold text-weekhead-text">Hs</th>
          </tr>
        </thead>
        <tbody>
          {employees.map((e, r) => (
            <EmployeeRow key={e.membershipId} e={e} days={days} types={types} cells={cells} external={external} issueAt={issueAt} holidays={holidays} closed={closed}
                         vacations={vacations} absences={absences} changes={changes} editable={editable} canOpen={!!onShiftClick} editing={!!editing} act={act}
                         copied={editing?.copied} {...rowSelection(sel, r)} hours={hours.get(e.membershipId) ?? 0} />
          ))}
          {showVacants && (
            <tr>
              <th scope="row" className="sticky left-0 z-10 border-b border-r border-slate-200 bg-red-50 px-3 py-1 text-left font-medium text-red-800">
                <div>Vacantes</div>
                <div className="font-normal text-red-400">Sin asignar</div>
              </th>
              {days.map((d, ci) => {
                const list = cells.get(cellKey(null, d)) ?? []
                return (
                  <td key={d} {...cellProps(editing ? act : null, null, d, 'h-12 border-b border-slate-100 bg-red-50/30 p-0.5 align-top',
                                                    ci >= vacantRow.selFrom && ci <= vacantRow.selTo, ci === vacantRow.cursor, editing?.copied)}>
                    <div className="@container flex h-full min-h-11 flex-col justify-center gap-0.5">
                      {list.length === 0 && <Removed list={changes?.removed.get(removedKey(null, d))} />}
                      {list.map((s) => { const marks = changes?.byShift.get(s.id); return (
                        <button key={s.id} type="button" disabled={!editable && !onShiftClick} {...chipEvents(!!editing, act, null, d, s)}
                                title={`Vacante: ${timeRange(s, '')}${s.notes ? ` · ${s.notes}` : ''}${marks ? `\n${changeTooltip(marks)}` : ''}`}
                                className="relative flex w-full flex-1 flex-col items-center justify-center rounded border border-dashed border-red-400 bg-surface px-1 py-0.5 text-center text-[length:clamp(10px,21cqw,15px)] leading-tight text-red-700 hover:bg-red-50">
                          <span className="block font-semibold">{s.breakStart ? `${hhmm(s.startTime)}–${hhmm(s.breakStart)}` : hhmm(s.startTime)}</span>
                          <span className="block">{s.breakStart ? `${hhmm(s.breakEnd)}–${hhmm(s.endTime)}` : hhmm(s.endTime)}{s.overnight ? '⁺' : ''}</span>
                          {marks && <span aria-hidden className="absolute bottom-0 right-0 h-0 w-0 border-b-[8px] border-l-[8px] border-b-sky-500 border-l-transparent" />}
                        </button>
                      ) })}
                      {editing ? (list.length === 0
                        ? <span aria-hidden="true" className="flex min-h-10 flex-1 items-center justify-center text-base text-red-200">+</span>
                        : ci === vacantRow.cursor && (
                          <button type="button" onClick={(ev) => { ev.stopPropagation(); editing.onOpen(null, d, undefined, true) }} aria-label={`Agregar otra vacante el ${d}`}
                                  className="min-h-3 w-full rounded text-[10px] text-red-300 hover:bg-red-50 hover:text-red-600">+</button>
                        )) : editable && (
                        <button type="button" onClick={() => onCellClick?.(null, d)} aria-label={`Agregar vacante el ${d}`}
                                className={`w-full flex-1 rounded text-red-200 hover:bg-red-50 hover:text-red-600 ${list.length ? 'min-h-3 text-[10px]' : 'min-h-10 text-base'}`}>
                          +
                        </button>
                      )}
                    </div>
                  </td>
                )
              })}
              <td className="border-b border-l border-slate-200 bg-red-50/30" />
            </tr>
          )}
          <tr>
            <th scope="row" className="sticky left-0 z-10 border-r border-slate-200 bg-slate-50 px-3 py-2 text-left">Cobertura</th>
            {coverage.map((c, i) => (
              <td key={days[i]} className={`py-2 text-center font-semibold tabular-nums ${c > 0 ? 'bg-slate-50' : opening[i] && !opening[i].hours ? 'bg-slate-50 font-normal text-slate-600' : 'bg-red-50 text-red-600'}`}>{c === 0 && opening[i] && !opening[i].hours ? 'Cerrado' : c}</td>
            ))}
            <td className="border-l border-slate-200 bg-slate-50" />
          </tr>
        </tbody>
      </table>
    </div>
  )
}

interface RowProps {
  e: PlanEmployee
  days: string[]
  types: Map<number, ShiftType>
  cells: Map<string, Shift[]>
  external: Map<string, ExternalShift[]>
  issueAt: Map<string, Issue[]>
  holidays: Map<string, string>
  /** Días en que el local no abre. */
  closed: Set<string>
  vacations: VacationRange[]
  absences: AbsenceRange[]
  changes?: ChangeIndex
  editable: boolean
  canOpen: boolean
  editing: boolean
  act: Actions
  copied?: Set<string>
  selFrom: number
  selTo: number
  cursor: number
  hours: number
}

/** Fila de una persona. Memorizada: todo lo que recibe conserva su identidad si no cambió. */
const EmployeeRow = memo(function EmployeeRow({ e, days, types, cells, external, issueAt, holidays, closed, vacations, absences, changes, editable, canOpen, editing, act, copied,
  selFrom, selTo, cursor, hours }: RowProps) {
  return (
    <tr>
      <th scope="row" className="sticky left-0 z-10 border-b border-r border-slate-200 bg-surface px-2 py-1 text-left font-medium sm:px-3">
        <div className="max-sm:line-clamp-2 sm:truncate">{e.firstName} {e.lastName}</div>
        <div className="flex items-center gap-1 truncate font-normal text-slate-400">
          <StaffTag type={e.staffType ?? (e.floater ? 'FLOATER' : null)} small />
          {e.otherBranch && <span className="rounded bg-sky-50 px-1 text-[10px] font-medium text-sky-700 ring-1 ring-sky-200" title={`Sucursal base: ${e.otherBranch}`}>{e.otherBranch}</span>}
          {!e.active && <span className="truncate">De baja</span>}
        </div>
      </th>
      {days.map((d, ci) => {
        const list = cells.get(cellKey(e.membershipId, d)) ?? []
        const warn = issueAt.get(`${e.membershipId}|${d}`)
        const away = external.get(`${e.membershipId}|${d}`) ?? []
        const vacation = vacations.some((v) => v.membershipId === e.membershipId && d >= v.startsOn && d <= v.endsOn)
        const absence = absences.find((a) => a.membershipId === e.membershipId && d >= a.startsOn && d <= a.endsOn)
        return (
          <td key={d} {...cellProps(editing ? act : null, e.membershipId, d, `relative h-12 border-b border-slate-100 p-0.5 align-top ${absence ? 'bg-absence' : vacation ? 'bg-vacation' : dayBg(holidays, closed, d)}`,
                                                      ci >= selFrom && ci <= selTo, ci === cursor, copied)}
              title={absence ? `${e.firstName} está ausente: ${ABSENCE_KINDS[absence.kind]}` : vacation ? `${e.firstName} está de vacaciones` : undefined}>
            {warn && (
              // Un puntito por causa (con el color de la causa), hasta tres
              <span title={warn.map((w) => `${issueKind(w.code).label}: ${w.message}`).join('\n')}
                    aria-label={`Alertas: ${[...new Set(warn.map((w) => issueKind(w.code).label))].join(', ')}`}
                    className="absolute right-0.5 top-0.5 z-[5] flex gap-0.5">
                {[...new Set(warn.map((w) => w.code))].slice(0, 3).map((c) => (
                  <span key={c} className={`h-2 w-2 rounded-full ring-1 ring-surface ${issueKind(c).dot}`} />
                ))}
              </span>
            )}
            <div className="@container flex h-full min-h-11 flex-col justify-center gap-0.5">
              {list.map((s) => {
                const t = s.shiftTypeId ? types.get(s.shiftTypeId) : undefined
                const color = t?.color ?? FALLBACK
                const marks = changes?.byShift.get(s.id)
                return (
                  <button key={s.id} type="button" disabled={!editable && !canOpen}
                          {...chipEvents(editing, act, e.membershipId, d, s)}
                          title={`${s.employeeName}: ${s.dayOff ? 'Franco' : timeRange(s, '')}${s.breakStart ? ' · cortado' : ''}${t ? ` · ${t.name}` : ''}${s.notes ? ` · ${s.notes}` : ''}${s.status === 'MODIFIED' ? ' · modificado' : ''}${marks ? `\n${changeTooltip(marks)}` : ''}`}
                          style={{ backgroundColor: `${color}22`, borderColor: color }}
                          className="relative flex w-full flex-1 flex-col items-center justify-center rounded border-l-4 px-1 py-0.5 text-center text-[length:clamp(10px,21cqw,15px)] leading-tight hover:brightness-95">
                    {marks && <span aria-hidden className="absolute bottom-0 right-0 h-0 w-0 border-b-[8px] border-l-[8px] border-b-sky-500 border-l-transparent" />}
                    {s.dayOff ? <span className="font-semibold text-slate-500">F</span> : s.breakStart ? (
                      <>
                        <span className="block whitespace-nowrap text-[length:clamp(9px,13cqw,13px)] font-semibold">{hhmm(s.startTime)}–{hhmm(s.breakStart)}</span>
                        <span className="block whitespace-nowrap text-[length:clamp(9px,13cqw,13px)] font-semibold">{hhmm(s.breakEnd)}–{hhmm(s.endTime)}{s.overnight ? '⁺' : ''}</span>
                      </>
                    ) : (
                      <>
                        <span className="block font-semibold">{hhmm(s.startTime)}</span>
                        <span className="block text-slate-600">{hhmm(s.endTime)}{s.overnight ? '⁺' : ''}</span>
                      </>
                    )}
                  </button>
                )
              })}
              {list.length === 0 && <Removed list={changes?.removed.get(removedKey(e.membershipId, d))} />}
              {away.map((x, i) => (
                <div key={`x${i}`} title={`En ${x.branchName}: ${x.dayOff ? 'franco' : timeRange(x, '')}`}
                     className="w-full truncate rounded border border-dashed border-slate-300 bg-slate-50 px-1 py-0.5 text-center leading-tight text-slate-400">
                  <span className="block truncate text-[10px]">{x.branchName}</span>
                  <span className="block">{x.dayOff ? 'F' : hhmm(x.startTime)}</span>
                </div>
              ))}
              {absence && list.length > 0 && <span className="block truncate rounded border-l-4 border-absence-bar text-center text-[10px] font-semibold leading-tight text-absence-text">Ausente</span>}
              {absence && list.length === 0 ? (
                <span className="flex min-h-10 flex-1 items-center justify-center rounded border-l-4 border-absence-bar text-[length:clamp(9px,18cqw,13px)] font-semibold text-absence-text">Ausente</span>
              ) : vacation && list.length === 0 ? (
                <span className="flex min-h-10 flex-1 items-center justify-center rounded border-l-4 border-vacation-bar text-[length:clamp(9px,18cqw,13px)] font-semibold text-vacation-text">Vacaciones</span>
              ) : editing ? (e.active && (list.length === 0
                ? <span aria-hidden="true" className="flex min-h-10 flex-1 items-center justify-center text-base text-slate-300">+</span>
                : ci === cursor && (
                  <button type="button" onClick={(ev) => { ev.stopPropagation(); act.open(e.membershipId, d, undefined, true) }}
                          aria-label={`Agregar otro turno a ${e.firstName} el ${d}`}
                          className="min-h-3 w-full rounded text-[10px] text-slate-400 hover:bg-indigo-100 hover:text-indigo-700">+</button>
                ))) : editable && e.active && (
                <button type="button" onClick={() => act.cellClick(e.membershipId, d)}
                        aria-label={`Agregar turno a ${e.firstName} el ${d}`}
                        className={`w-full flex-1 rounded text-slate-300 hover:bg-indigo-50 hover:text-indigo-600 ${list.length ? 'min-h-3 text-[10px]' : 'min-h-10 text-base'}`}>
                  +
                </button>
              )}
            </div>
          </td>
        )
      })}
      <td className="border-b border-l border-slate-200 px-2 text-right tabular-nums">{hours}</td>
    </tr>
  )
})

/** Rastro tenue de un turno quitado después de publicar (quién y cuándo, en el globito). */
function Removed({ list }: { list?: import('./shiftChanges').ShiftChange[] }) {
  if (!list?.length) return null
  return (
    <span title={`Turno quitado: ${list[0].before ?? ''}\n${changeTooltip(list)}`}
          className="block truncate rounded border border-dashed border-red-300 px-1 text-center text-[10px] leading-tight text-red-500">
      Quitado
    </span>
  )
}
