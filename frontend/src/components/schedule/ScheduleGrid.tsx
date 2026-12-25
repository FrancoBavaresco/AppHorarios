import { useEffect, useRef } from 'react'
import type React from 'react'
import type { VacationRange } from '../../types/vacation'
import type { ExternalShift, Issue, PlanEmployee, Shift, ShiftType } from '../../types/schedule'
import { StaffTag } from '../ui'
import { cellKey, inSelection, type Row, type Selection } from './gridEditing'
import { changeTooltip, removedKey, type ChangeIndex } from './shiftChanges'
import { issueKind } from './issueKinds'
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
}

export interface GridEditing {
  selection: Selection | null
  /** Celdas copiadas (se marcan con borde punteado). */
  copied: Set<string>
  onPointer: (row: Row, date: string, opts: { extend: boolean; shift?: Shift }) => void
  onOpen: (row: Row, date: string, shift?: Shift, addNew?: boolean) => void
}

const FALLBACK = '#64748b'

/** Grilla empleados × días con cobertura diaria y total de horas del período visible. */
export default function ScheduleGrid({ days, employees, shifts, shiftTypes, issues, editable, elsewhere = [], onCellClick, onShiftClick, editing, changes, vacations = [] }: Props) {
  const onVacation = (membershipId: number, d: string) => vacations.some((v) => v.membershipId === membershipId && d >= v.startsOn && d <= v.endsOn)
  const types = new Map(shiftTypes.map((t) => [t.id, t]))
  const cell = new Map<string, Shift[]>()
  for (const s of shifts) {
    const k = `${s.membershipId}|${s.workDate}`
    cell.set(k, [...(cell.get(k) ?? []), s])
  }
  const external = new Map<string, ExternalShift[]>()
  for (const x of elsewhere) {
    const k = `${x.membershipId}|${x.workDate}`
    external.set(k, [...(external.get(k) ?? []), x])
  }
  const vacantsByDay = new Map<string, Shift[]>()
  for (const s of shifts) if (s.membershipId == null) vacantsByDay.set(s.workDate, [...(vacantsByDay.get(s.workDate) ?? []), s])
  const showVacants = editable || vacantsByDay.size > 0
  const issueAt = new Map<string, Issue[]>()
  for (const i of issues) {
    if (i.membershipId == null || !i.date) continue
    const k = `${i.membershipId}|${i.date}`
    issueAt.set(k, [...(issueAt.get(k) ?? []), i])
  }
  const rowIndex = new Map<Row, number>(employees.map((e, i) => [e.membershipId, i]))
  if (showVacants) rowIndex.set(null, employees.length)
  const sel = editing?.selection ?? null
  /** Clases y eventos de una celda en modo edición (selección, cursor y celdas copiadas). */
  const cellProps = (row: Row, d: string, c: number, base: string) => {
    if (!editing) return { className: base }
    const r = rowIndex.get(row) ?? -1
    const selected = inSelection(sel, r, c)
    const cursor = sel?.focus.r === r && sel?.focus.c === c
    const copied = editing.copied.has(cellKey(row, d))
    return {
      className: `${selected ? base.replace(/ bg-\S+/g, '') + ' bg-indigo-50' : base} cursor-pointer select-none scroll-ml-24 sm:scroll-ml-36 scroll-mt-14 scroll-mb-44 sm:scroll-mb-32 ${cursor ? 'outline outline-2 -outline-offset-2 outline-indigo-600' : copied ? 'outline-dashed outline-2 -outline-offset-2 outline-indigo-400' : ''}`,
      'aria-selected': selected,
      'data-cell': cellKey(row, d),
      onClick: (ev: React.MouseEvent) => editing.onPointer(row, d, { extend: ev.shiftKey }),
      onDoubleClick: () => editing.onOpen(row, d),
    }
  }
  const chipEvents = (row: Row, d: string, s: Shift) => editing ? {
    onClick: (ev: React.MouseEvent) => { ev.stopPropagation(); editing.onPointer(row, d, { extend: ev.shiftKey, shift: s }) },
    onDoubleClick: (ev: React.MouseEvent) => { ev.stopPropagation(); editing.onOpen(row, d, s) },
  } : { onClick: () => onShiftClick?.(s) }
  const isCursor = (row: Row, c: number) => sel?.focus.r === rowIndex.get(row) && sel?.focus.c === c
  const daySet = new Set(days)
  const holidays = useHolidays(days[0], days[days.length - 1])
  const dayBg = (d: string) => (holidays.has(d) ? 'bg-emerald-50' : isWeekend(d) ? 'bg-slate-50' : '')
  const coverage = days.map((d) => new Set(shifts.filter((s) => s.workDate === d && !s.dayOff && s.membershipId != null).map((s) => s.membershipId)).size)
  const hoursOf = (m: number) => shifts.filter((s) => s.membershipId === m && daySet.has(s.workDate)).reduce((a, s) => a + s.hours, 0)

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
            {days.map((d) => {
              const isToday = d === todayIso()
              const holiday = holidays.get(d)
              return (
                <th key={d} scope="col" data-day={d} aria-current={isToday ? 'date' : undefined} title={holiday ? `Feriado: ${holiday}` : undefined}
                    className={`sticky top-0 z-20 min-w-12 border-b sm:min-w-14 border-slate-200 px-1 py-1 text-center font-medium ${isToday ? 'bg-surface text-indigo-600 font-bold' : holiday ? 'bg-emerald-100 text-emerald-800' : isWeekend(d) ? 'bg-weekhead-weekend text-weekhead-text' : 'bg-weekhead text-weekhead-text'} ${holiday ? 'border-t-4 border-t-emerald-500' : ''}`}>
                  <div className={`uppercase ${isToday ? 'text-indigo-600' : holiday ? 'text-emerald-700' : 'opacity-75'}`}>{isToday ? 'hoy' : weekdayShort(d)}</div>
                  {holiday && <span className="sr-only">Feriado: {holiday}</span>}
                  <div className="text-sm">{dayNum(d)}</div>
                </th>
              )
            })}
            <th scope="col" className="sticky top-0 z-20 border-b border-l border-white/15 bg-weekhead px-2 text-right font-semibold text-weekhead-text">Hs</th>
          </tr>
        </thead>
        <tbody>
          {employees.map((e) => (
            <tr key={e.membershipId}>
              <th scope="row" className="sticky left-0 z-10 border-b border-r border-slate-200 bg-surface px-2 py-1 text-left font-medium sm:px-3">
                <div className="max-sm:line-clamp-2 sm:truncate">{e.firstName} {e.lastName}</div>
                <div className="flex items-center gap-1 truncate font-normal text-slate-400">
                  <StaffTag type={e.staffType ?? (e.floater ? 'FLOATER' : null)} small />
                  {e.otherBranch && <span className="rounded bg-sky-50 px-1 text-[10px] font-medium text-sky-700 ring-1 ring-sky-200" title={`Sucursal base: ${e.otherBranch}`}>{e.otherBranch}</span>}
                  {!e.active && <span className="truncate">De baja</span>}
                </div>
              </th>
              {days.map((d, ci) => {
                const list = cell.get(`${e.membershipId}|${d}`) ?? []
                const warn = issueAt.get(`${e.membershipId}|${d}`)
                const away = external.get(`${e.membershipId}|${d}`) ?? []
                const vacation = onVacation(e.membershipId, d)
                return (
                  <td key={d} {...cellProps(e.membershipId, d, ci, `relative h-12 border-b border-slate-100 p-0.5 align-top ${vacation ? 'bg-vacation' : dayBg(d)}`)}
                      title={vacation ? `${e.firstName} está de vacaciones` : undefined}>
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
                          <button key={s.id} type="button" disabled={!editable && !onShiftClick}
                                  {...chipEvents(e.membershipId, d, s)}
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
                      {vacation && list.length === 0 ? (
                        <span className="flex min-h-10 flex-1 items-center justify-center rounded border-l-4 border-vacation-bar text-[length:clamp(9px,18cqw,13px)] font-semibold text-vacation-text">Vacaciones</span>
                      ) : editing ? (e.active && (list.length === 0
                        ? <span aria-hidden="true" className="flex min-h-10 flex-1 items-center justify-center text-base text-slate-300">+</span>
                        : isCursor(e.membershipId, ci) && (
                          <button type="button" onClick={(ev) => { ev.stopPropagation(); editing.onOpen(e.membershipId, d, undefined, true) }}
                                  aria-label={`Agregar otro turno a ${e.firstName} el ${d}`}
                                  className="min-h-3 w-full rounded text-[10px] text-slate-400 hover:bg-indigo-100 hover:text-indigo-700">+</button>
                        ))) : editable && e.active && (
                        <button type="button" onClick={() => onCellClick?.(e.membershipId, d)}
                                aria-label={`Agregar turno a ${e.firstName} el ${d}`}
                                className={`w-full flex-1 rounded text-slate-300 hover:bg-indigo-50 hover:text-indigo-600 ${list.length ? 'min-h-3 text-[10px]' : 'min-h-10 text-base'}`}>
                          +
                        </button>
                      )}
                    </div>
                  </td>
                )
              })}
              <td className="border-b border-l border-slate-200 px-2 text-right tabular-nums">{hoursOf(e.membershipId)}</td>
            </tr>
          ))}
          {showVacants && (
            <tr>
              <th scope="row" className="sticky left-0 z-10 border-b border-r border-slate-200 bg-red-50 px-3 py-1 text-left font-medium text-red-800">
                <div>Vacantes</div>
                <div className="font-normal text-red-400">Sin asignar</div>
              </th>
              {days.map((d, ci) => {
                const list = vacantsByDay.get(d) ?? []
                return (
                  <td key={d} {...cellProps(null, d, ci, 'h-12 border-b border-slate-100 bg-red-50/30 p-0.5 align-top')}>
                    <div className="@container flex h-full min-h-11 flex-col justify-center gap-0.5">
                      {list.length === 0 && <Removed list={changes?.removed.get(removedKey(null, d))} />}
                      {list.map((s) => { const marks = changes?.byShift.get(s.id); return (
                        <button key={s.id} type="button" disabled={!editable && !onShiftClick} {...chipEvents(null, d, s)}
                                title={`Vacante: ${timeRange(s, '')}${s.notes ? ` · ${s.notes}` : ''}${marks ? `\n${changeTooltip(marks)}` : ''}`}
                                className="relative flex w-full flex-1 flex-col items-center justify-center rounded border border-dashed border-red-400 bg-surface px-1 py-0.5 text-center text-[length:clamp(10px,21cqw,15px)] leading-tight text-red-700 hover:bg-red-50">
                          <span className="block font-semibold">{s.breakStart ? `${hhmm(s.startTime)}–${hhmm(s.breakStart)}` : hhmm(s.startTime)}</span>
                          <span className="block">{s.breakStart ? `${hhmm(s.breakEnd)}–${hhmm(s.endTime)}` : hhmm(s.endTime)}{s.overnight ? '⁺' : ''}</span>
                          {marks && <span aria-hidden className="absolute bottom-0 right-0 h-0 w-0 border-b-[8px] border-l-[8px] border-b-sky-500 border-l-transparent" />}
                        </button>
                      ) })}
                      {editing ? (list.length === 0
                        ? <span aria-hidden="true" className="flex min-h-10 flex-1 items-center justify-center text-base text-red-200">+</span>
                        : isCursor(null, ci) && (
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
              <td key={days[i]} className={`py-2 text-center font-semibold tabular-nums ${c === 0 ? 'bg-red-50 text-red-600' : 'bg-slate-50'}`}>{c}</td>
            ))}
            <td className="border-l border-slate-200 bg-slate-50" />
          </tr>
        </tbody>
      </table>
    </div>
  )
}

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
