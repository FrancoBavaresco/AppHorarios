import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import { Link, useParams, useSearchParams } from 'react-router-dom'
import CopyDialog from '../../components/schedule/CopyDialog'
import GridToolbar, { ShortcutsHelp } from '../../components/schedule/GridToolbar'
import ScheduleGrid from '../../components/schedule/ScheduleGrid'
import {
  bounds, cellKey, copySelection, deleteItems, loadClip, pasteItems, saveClip, shiftsByCell, templateItems,
  type Clip, type Row, type Selection,
} from '../../components/schedule/gridEditing'
import AbsenceDialog from '../../components/absence/AbsenceDialog'
import { BranchHoursDialog } from '../../components/branch/PlanEditor'
import { periodSummary } from '../../utils/openingHours'
import ShiftDialog from '../../components/schedule/ShiftDialog'
import { indexChanges, when } from '../../components/schedule/shiftChanges'
import { IssueFilter, IssueList } from '../../components/schedule/IssueList'
import { Alert, Button, Card, InfoNote, Modal, Notice, StaffTag } from '../../components/ui'
import { ApiError } from '../../services/api'
import { branchesApi } from '../../services/branches'
import { schedulesApi } from '../../services/schedules'
import type { Branch } from '../../types/branch'
import type { AuditEntry, BatchItem, Issue, PlanEmployee, ScheduleDetail, Shift, ShiftInput, ShiftType, VersionSummary } from '../../types/schedule'
import { addDays, daysOfMonth, mondayOf, monthLabel, pad, shortDate, todayIso, weekdayShort } from '../../utils/dates'
import { formatDateTime } from '../../utils/format'
import { actionLabels, describeChange } from '../../utils/history'
import { StatusPill } from '../branches/BranchSchedules'
import DownloadButton from '../../components/DownloadButton'
import { confirmAction } from '../../components/confirm'
import { usePageTitle } from '../../hooks/usePageTitle'

type Tab = 'issues' | 'changes' | 'versions'
type Dialog =
  | { kind: 'shift'; shift?: Shift; membershipId: number | null; workDate: string }
  | { kind: 'copy' }
  | { kind: 'publish' }
  | { kind: 'version'; n: number }
  | null


/** Suma como filas al personal que rota agregado a mano (una fila por persona: nunca se repite). */
function withAdded(d: ScheduleDetail, added: Set<number>): ScheduleDetail {
  const inGrid = new Set(d.employees.map((e) => e.membershipId))
  const extra = d.candidates.filter((c) => added.has(c.membershipId) && !inGrid.has(c.membershipId))
  const ids = new Set([...inGrid, ...extra.map((c) => c.membershipId)])
  return { ...d, employees: [...d.employees, ...extra], candidates: d.candidates.filter((c) => !ids.has(c.membershipId)) }
}

export default function ScheduleEditorPage() {
  const id = Number(useParams().id)
  const [params] = useSearchParams()
  const [data, setData] = useState<ScheduleDetail | null>(null)
  const [issues, setIssues] = useState<Issue[]>([])
  const [changes, setChanges] = useState<AuditEntry[]>([])
  const [versions, setVersions] = useState<VersionSummary[]>([])
  const [view, setView] = useState<'month' | 'week'>(() => (window.matchMedia('(max-width: 639px)').matches ? 'week' : 'month'))
  const [more, setMore] = useState(false)
  const [weekStart, setWeekStart] = useState<string | null>(null)
  const [tab, setTab] = useState<Tab>('issues')
  // Filtro de alertas por causa (null = todas)
  const [issueFilter, setIssueFilter] = useState<string | null>(null)
  const [dialog, setDialog] = useState<Dialog>(null)
  const [message, setMessage] = useState<{ ok: boolean; text: string } | null>(
    params.get('copied') ? { ok: true, text: `Calendario creado con ${params.get('copied')} turnos copiados del mes anterior.` } : null)
  const [loadError, setLoadError] = useState<string | null>(null)
  const [branches, setBranches] = useState<Branch[]>([])
  const [exporting, setExporting] = useState(false)
  // edición tipo planilla
  const [sel, setSel] = useState<Selection | null>(null)
  const [clip, setClip] = useState<Clip | null>(loadClip)
  const [copied, setCopied] = useState<Set<string>>(new Set())
  const [multi, setMulti] = useState(false)
  const [pasteMode, setPasteMode] = useState(false)
  const [busy, setBusy] = useState(false)
  const [note, setNote] = useState<{ ok: boolean; text: string } | null>(null)
  const [hoursOpen, setHoursOpen] = useState(false)
  const [help, setHelp] = useState(false)
  const keyHandler = useRef<(e: KeyboardEvent) => void>(() => {})
  // Personal que rota agregado a mano: tiene fila aunque todavía no tenga turnos (se conserva al recargar)
  const added = useRef<Set<number>>(new Set())

  useEffect(() => { branchesApi.list().then(setBranches).catch(() => {}) }, [])

  // Lo que se guarda se ve apenas llega la planilla; alertas e historial se actualizan de fondo, sin trabar la edición
  const round = useRef(0)
  const [absent, setAbsent] = useState<Shift | null>(null)
  const reload = useCallback(async () => {
    const n = ++round.current
    const current = () => n === round.current // una recarga más nueva manda sobre la anterior
    const d = await schedulesApi.get(id)
    if (!current()) return
    setData(withAdded(d, added.current))
    schedulesApi.issues(id).then((i) => { if (current()) setIssues(i) }).catch(() => {})
    schedulesApi.changes(id).then((c) => { if (current()) setChanges(c) }).catch(() => {})
  }, [id])
  // Las versiones solo cambian al publicar
  const loadVersions = useCallback(() => schedulesApi.versions(id).then(setVersions).catch(() => {}), [id])
  useEffect(() => { loadVersions() }, [loadVersions])
  usePageTitle(data && `${monthLabel(data.schedule.year, data.schedule.month)} · ${data.schedule.branchName}`)

  useEffect(() => {
    reload().catch(() => setLoadError('Calendario no encontrado.'))
  }, [reload])

  // Cambios por turno (solo los posteriores a la publicación quedan en el historial)
  const changeIndex = useMemo(() => indexChanges(changes), [changes])

  const monthDays = useMemo(() => (data ? daysOfMonth(data.schedule.year, data.schedule.month) : []), [data])
  const week = weekStart ?? (monthDays[0] ? mondayOf(monthDays.includes(todayIso()) ? todayIso() : monthDays[0]) : '')
  const visibleDays = view === 'month' ? monthDays : Array.from({ length: 7 }, (_, i) => addDays(week, i))
  const gridDays = useMemo(() => visibleDays.filter((d) => d >= monthDays[0] && d <= monthDays[monthDays.length - 1]),
    // eslint-disable-next-line react-hooks/exhaustive-deps
    [view, week, monthDays])

  useEffect(() => { setSel(null) }, [view, week])
  useEffect(() => {
    const listener = (e: KeyboardEvent) => keyHandler.current(e)
    window.addEventListener('keydown', listener)
    return () => window.removeEventListener('keydown', listener)
  }, [])
  // la celda activa siempre a la vista al moverse con el teclado
  useEffect(() => {
    if (!sel || !data) return
    const rows: Row[] = [...data.employees.map((e) => e.membershipId), null]
    const el = document.querySelector(`[data-cell="${cellKey(rows[sel.focus.r], gridDays[sel.focus.c])}"]`)
    el?.scrollIntoView({ block: 'nearest', inline: 'nearest' })
  }, [sel, data, gridDays])

  function addRow(p: PlanEmployee) {
    added.current.add(p.membershipId)
    setData((d) => d && withAdded(d, added.current))
  }

  if (loadError) return <Alert>{loadError}</Alert>
  if (!data) return <p className="text-slate-500">Cargando…</p>

  const { schedule } = data
  const published = schedule.status === 'PUBLISHED'
  const first = monthDays[0]
  const last = monthDays[monthDays.length - 1]
  const counts = { ERROR: 0, WARNING: 0, INFO: 0 }
  issues.forEach((i) => counts[i.severity]++)

  async function saveShift(input: ShiftInput, shift?: Shift) {
    if (shift) await schedulesApi.updateShift(id, shift.id, input)
    else await schedulesApi.createShift(id, input)
    await reload()
  }

  // ------------------------------------------------------------------ edición tipo planilla
  const rows: Row[] = [...data.employees.map((e) => e.membershipId), null]
  const byCell = shiftsByCell(data.shifts)
  const typeMap = new Map(data.shiftTypes.map((t) => [t.id, t]))
  const templates = data.shiftTypes.filter((t) => t.active)
  const posOf = (row: Row, date: string) => ({ r: rows.indexOf(row), c: gridDays.indexOf(date) })
  const single = !!sel && sel.anchor.r === sel.focus.r && sel.anchor.c === sel.focus.c
  const nameOf = (row: Row) => row === null ? 'Vacantes' : data.employees.find((e) => e.membershipId === row)?.firstName ?? ''
  const selectionLabel = !sel ? null : single
    ? `${nameOf(rows[sel.focus.r])} · ${weekdayShort(gridDays[sel.focus.c])} ${shortDate(gridDays[sel.focus.c])}`
    : (() => { const b = bounds(sel); return `${b.r1 - b.r0 + 1} × ${b.c1 - b.c0 + 1} celdas` })()

  function open(row: Row, date: string, shift?: Shift, addNew = false) {
    const list = byCell.get(cellKey(row, date)) ?? []
    const target = addNew ? undefined : shift ?? list[0]
    const emp = data!.employees.find((e) => e.membershipId === row)
    if (!target && emp && !emp.active) return // de baja: no se le cargan turnos nuevos
    setDialog({ kind: 'shift', shift: target, membershipId: row, workDate: date })
  }

  async function run(items: BatchItem[], done: string) {
    if (!items.length) { setNote({ ok: false, text: 'No hay nada para cambiar en la selección.' }); return }
    setBusy(true)
    setNote(null)
    try {
      const r = await schedulesApi.batch(id, items)
      await reload()
      const skipped = r.skipped ? ` · ${r.skipped} sin aplicar: ${r.skippedReasons.slice(0, 2).join('; ')}${r.skippedReasons.length > 2 ? '…' : ''}` : ''
      setNote({ ok: r.skipped === 0, text: `${done}: ${r.applied} cambio(s)${skipped}` })
    } catch (err) {
      setNote({ ok: false, text: err instanceof ApiError ? err.message : 'No se pudo conectar con el servidor.' })
    } finally {
      setBusy(false)
    }
  }

  function copy() {
    if (!sel) return
    const c = copySelection(sel, rows, gridDays, byCell, typeMap)
    setClip(c)
    saveClip(c)
    const b = bounds(sel)
    const keys = new Set<string>()
    for (let r = b.r0; r <= b.r1; r++) for (let k = b.c0; k <= b.c1; k++) keys.add(cellKey(rows[r], gridDays[k]))
    setCopied(keys)
    setNote({ ok: true, text: 'Copiado. Elegí dónde pegarlo (Ctrl+V o «Pegar»).' })
  }

  function paste(target: Selection | null = sel) {
    if (!clip || !target) return
    run(pasteItems(clip, target, rows, gridDays, byCell), 'Pegado')
  }

  async function remove(confirmFirst = true) {
    if (!sel) return
    const items = deleteItems(sel, rows, gridDays, byCell)
    if (!items.length) return
    if (confirmFirst && (published || items.length > 1)
        && !(await confirmAction({
          title: items.length === 1 ? '¿Quitar el turno?' : `¿Quitar ${items.length} turnos?`,
          text: published ? 'El calendario está publicado: se avisa al personal.' : undefined,
          action: items.length === 1 ? 'Quitar turno' : 'Quitar turnos',
        }))) return
    run(items, 'Quitado')
  }

  function applyTemplate(t: ShiftType) {
    if (sel) run(templateItems(t, sel, rows, gridDays, byCell), `«${t.name}» asignado`)
  }

  function clearClip() {
    setClip(null)
    saveClip(null)
    setCopied(new Set())
    setPasteMode(false)
  }

  function onPointer(row: Row, date: string, opts: { extend: boolean; shift?: Shift }) {
    const p = posOf(row, date)
    if (p.r < 0 || p.c < 0) return
    if (pasteMode && clip) {
      const target = { anchor: p, focus: p }
      setSel(target)
      paste(target)
      return
    }
    if ((opts.extend || multi) && sel) { setSel({ anchor: sel.anchor, focus: p }); return }
    if (single && sel!.focus.r === p.r && sel!.focus.c === p.c) { open(row, date, opts.shift); return }
    setSel({ anchor: p, focus: p })
  }

  keyHandler.current = (e: KeyboardEvent) => {
    if (dialog || help || busy) return
    const t = e.target as HTMLElement | null
    if (t?.closest('input, textarea, select, [contenteditable="true"], [role="dialog"]')) return
    const mod = e.ctrlKey || e.metaKey
    const moves: Record<string, [number, number]> = { ArrowUp: [-1, 0], ArrowDown: [1, 0], ArrowLeft: [0, -1], ArrowRight: [0, 1] }
    if (moves[e.key] && !mod) {
      e.preventDefault()
      if (!sel) { setSel({ anchor: { r: 0, c: 0 }, focus: { r: 0, c: 0 } }); return }
      const [dr, dc] = moves[e.key]
      const f = { r: Math.min(rows.length - 1, Math.max(0, sel.focus.r + dr)), c: Math.min(gridDays.length - 1, Math.max(0, sel.focus.c + dc)) }
      setSel(e.shiftKey ? { anchor: sel.anchor, focus: f } : { anchor: f, focus: f })
      return
    }
    if (e.key === 'Escape') { if (clip) clearClip(); else setSel(null); return }
    if (e.key === '?') { setHelp(true); return }
    if (!sel) return
    const k = e.key.toLowerCase()
    if ((e.key === 'Enter' || e.key === 'F2') && !mod) { e.preventDefault(); open(rows[sel.focus.r], gridDays[sel.focus.c]); return }
    if (mod && k === 'c') { e.preventDefault(); copy(); return }
    if (mod && k === 'x') { e.preventDefault(); copy(); remove(false); return }
    if (mod && k === 'v') { e.preventDefault(); paste(); return }
    if (e.key === 'Delete' || e.key === 'Backspace') { e.preventDefault(); remove(); return }
    if (!mod && !e.altKey && /^[1-9]$/.test(e.key) && templates[Number(e.key) - 1]) { e.preventDefault(); applyTemplate(templates[Number(e.key) - 1]) }
  }

  return (
    <div className="space-y-3 sm:space-y-4">
      <Link to={`/schedules?month=${schedule.year}-${pad(schedule.month)}`} className="hidden text-sm link sm:inline">← Horarios</Link>
      <div className="flex flex-wrap items-center gap-x-3 gap-y-1">
        <h1 className="text-lg font-bold sm:text-2xl">{monthLabel(schedule.year, schedule.month)} <span className="font-normal text-slate-500">· {schedule.branchName}</span></h1>
        <StatusPill s={schedule} />
        <span className="hidden text-xs text-slate-600 sm:inline">Zona horaria: {data.timeZone}</span>
        {changes[0] && (
          <button type="button" onClick={() => { setTab('changes'); document.getElementById('schedule-tabs')?.scrollIntoView({ behavior: 'smooth' }) }}
                  className="hidden text-xs text-slate-600 hover:link sm:inline" title="Ver el historial completo">
            Último cambio: {changes[0].actorName ?? 'sistema'} · {when(changes[0].at)}
          </button>
        )}
      </div>

      <OpeningLine summary={data.openingHours || data.openingHistory?.length ? periodSummary(data, gridDays.filter((d) => d >= first && d <= last)) : null}
                   defined={!!data.openingHours} onChange={() => setHoursOpen(true)} />

      {message && <Notice ok={message.ok}>{message.text}</Notice>}

      <div className="flex flex-wrap items-center gap-2">
        <div className="flex rounded-lg border border-slate-300 bg-surface p-0.5 text-sm" role="tablist" aria-label="Vista">
          {(['month', 'week'] as const).map((v) => (
            <button key={v} role="tab" aria-selected={view === v} onClick={() => setView(v)}
                    className={`rounded-md px-3 py-2 sm:py-1 max-sm:min-h-11 ${view === v ? 'bg-indigo-600 text-white' : 'text-slate-600'}`}>
              {v === 'month' ? 'Mes' : 'Semana'}
            </button>
          ))}
        </div>
        {view === 'week' && (
          <div className="flex items-center gap-1 text-sm">
            <button className="rounded-md border border-slate-300 bg-surface px-3 py-2 sm:px-2 sm:py-1 max-sm:min-h-11 max-sm:min-w-11 disabled:opacity-40" aria-label="Semana anterior"
                    disabled={week <= first} onClick={() => setWeekStart(addDays(week, -7))}>‹</button>
            <span className="px-1">{shortDate(week)} – {shortDate(addDays(week, 6))}</span>
            <button className="rounded-md border border-slate-300 bg-surface px-3 py-2 sm:px-2 sm:py-1 max-sm:min-h-11 max-sm:min-w-11 disabled:opacity-40" aria-label="Semana siguiente"
                    disabled={addDays(week, 7) > last} onClick={() => setWeekStart(addDays(week, 7))}>›</button>
          </div>
        )}
        {/* En el celular, copiar y exportar quedan detrás de «Más» para dejarle lugar a la planilla */}
        <button type="button" onClick={() => setMore((v) => !v)} aria-expanded={more}
                className="ml-auto min-h-11 rounded-lg border border-slate-300 bg-surface px-3 text-sm font-medium sm:hidden">{more ? 'Menos' : 'Más'}</button>
        <Button className="sm:hidden" onClick={() => setDialog({ kind: 'publish' })}>Publicar</Button>
        <div className={`${more ? 'flex w-full' : 'hidden'} flex-wrap gap-2 sm:ml-auto sm:flex sm:w-auto`}>
          <button onClick={() => setDialog({ kind: 'copy' })}
                  className="rounded-lg border border-slate-300 bg-surface px-3 py-2 text-sm font-medium hover:bg-slate-50">
            Copiar horarios
          </button>
          <button disabled={exporting}
                  onClick={async () => {
                    setExporting(true)
                    try { await schedulesApi.exportExcel(id) } catch { setMessage({ ok: false, text: 'No se pudo exportar.' }) } finally { setExporting(false) }
                  }}
                  className="rounded-lg border border-slate-300 bg-surface px-3 py-2 text-sm font-medium hover:bg-slate-50 disabled:opacity-50">
            {exporting ? 'Exportando…' : 'Exportar Excel'}
          </button>
          <DownloadButton label="Imprimir (PDF)" download={() => schedulesApi.exportPdf(id)}
                          onError={() => setMessage({ ok: false, text: 'No se pudo exportar.' })} />
          <Button className="max-sm:hidden" onClick={() => setDialog({ kind: 'publish' })}>{published ? 'Publicar nueva versión' : 'Publicar'}</Button>
        </div>
      </div>

      {data.employees.length === 0 ? (
        <Card><p className="text-sm text-slate-500">La sucursal no tiene personal. <Link to={`/employees/new?branchId=${schedule.branchId}`} className="link">Agregá un empleado</Link> o trasladá a alguien para planificar.</p></Card>
      ) : (
        <>
          {data.candidates.length > 0 && (
            <div className="flex flex-wrap items-center gap-2 text-sm">
              <span className="font-medium text-slate-700">Agregar a la planilla:</span>
              {data.candidates.map((c) => (
                <button key={c.membershipId} onClick={() => addRow(c)}
                        title={c.otherBranch ? `Sucursal base: ${c.otherBranch}` : undefined}
                        className="flex items-center gap-1.5 rounded-full border border-dashed border-slate-300 bg-surface px-3 py-1 hover:border-indigo-400 hover:bg-indigo-50">
                  <span aria-hidden className="text-indigo-600">+</span>
                  {c.firstName} {c.lastName}
                  <StaffTag type={c.staffType} small />
                </button>
              ))}
            </div>
          )}
          <ScheduleGrid days={gridDays} employees={data.employees}
                        shifts={data.shifts} shiftTypes={data.shiftTypes} issues={issues} editable elsewhere={data.elsewhere} vacations={data.vacations} absences={data.absences} opening={data}
                        editing={{ selection: sel, copied, onPointer, onOpen: open }} changes={changeIndex} />
          <GridToolbar selectionLabel={selectionLabel} single={single} clipLabel={clip?.label ?? null} templates={templates}
                       multi={multi} pasteMode={pasteMode} busy={busy} note={note}
                       onEdit={() => sel && open(rows[sel.focus.r], gridDays[sel.focus.c])}
                       onCopy={copy} onPaste={() => paste()} onDelete={() => remove()} onTemplate={applyTemplate}
                       onToggleMulti={() => setMulti(!multi)} onTogglePasteMode={() => setPasteMode(!pasteMode)}
                       onClearClip={clearClip} onHelp={() => setHelp(true)} />
        </>
      )}
      {hoursOpen && (
        <BranchHoursDialog branchId={schedule.branchId} branchName={schedule.branchName} initial={data.openingHours ?? null} specials={data.specialSeasons} onClose={() => setHoursOpen(false)}
                           onSaved={async () => { await reload(); setHoursOpen(false); setMessage({ ok: true, text: 'Horario del local guardado. Si algún turno quedó afuera, está marcado en las alertas.' }) }} />
      )}
      {help && <ShortcutsHelp onClose={() => setHelp(false)} />}

      <details className="text-sm text-slate-600">
        <summary className="w-fit cursor-pointer font-medium link">¿Qué significan los colores?</summary>
        <div className="mt-2 flex flex-wrap gap-3">
        {data.shiftTypes.filter((t) => t.active).map((t) => (
          <span key={t.id} className="flex items-center gap-1">
            <span className="h-3 w-3 rounded" style={{ backgroundColor: t.color }} />{t.name}
          </span>
        ))}
        <Link to="/templates" className="font-medium link">Editar plantillas</Link>
        <span>⁺ termina al día siguiente · <span className="inline-flex gap-0.5 align-middle"><span className="h-2 w-2 rounded-full bg-violet-500" /><span className="h-2 w-2 rounded-full bg-orange-500" /><span className="h-2 w-2 rounded-full bg-sky-500" /></span> alertas (el color indica la causa) · <span className="inline-block h-3 w-3 rounded-sm border-t-4 border-emerald-500 bg-emerald-100 align-middle" /> feriado · <span className="inline-block h-3 w-3 rounded-sm border-l-4 border-vacation-bar bg-vacation align-middle" /> vacaciones · <span className="inline-block h-3 w-4 rounded border border-dashed border-slate-400 align-middle" /> en otra sucursal</span>
        </div>
      </details>

      <Card className="scroll-mt-4 p-0">
        <div id="schedule-tabs" className="flex border-b border-slate-200 text-sm" role="tablist">
          {([
            ['issues', `Alertas (${issues.length})`],
            ['changes', `Historial (${changes.length})`],
            ['versions', `Versiones (${versions.length})`],
          ] as const).map(([k, label]) => (
            <button key={k} role="tab" aria-selected={tab === k} onClick={() => setTab(k)}
                    className={`px-4 py-3 font-medium ${tab === k ? 'border-b-2 border-indigo-600 text-indigo-700' : 'text-slate-500'}`}>
              {label}
            </button>
          ))}
        </div>
        <div className="p-4">
          {tab === 'issues' && (issues.length === 0 ? <p className="text-sm text-slate-500">Sin alertas de planificación.</p> : (
            <>
              <p className="mb-3 text-sm text-slate-600">{counts.ERROR} errores · {counts.WARNING} advertencias · {counts.INFO} avisos</p>
              <div className="mb-3"><IssueFilter issues={issues} value={issueFilter} onChange={setIssueFilter} /></div>
              <IssueList issues={issues.filter((i) => !issueFilter || i.code === issueFilter)} />
            </>
          ))}
          {tab === 'changes' && (changes.length === 0 ? <p className="text-sm text-slate-500">Sin movimientos.</p> : (
            <>
              {!published && <p className="mb-3 text-sm text-slate-600">Los cambios en borrador son libres; se registran a partir de la primera publicación.</p>}
              <ol className="space-y-3 border-l border-slate-200 pl-4">
                {changes.map((c, k) => (
                  <li key={k} className="text-sm">
                    <p><span className="font-medium">{actionLabels[c.action] ?? c.action}</span>
                      {c.actorName && <span className="text-slate-500"> · por {c.actorName}</span>}</p>
                    {describeChange(c) && <p className="text-slate-600">{describeChange(c)}</p>}
                    <p className="text-xs text-slate-500">{formatDateTime(c.at)}</p>
                  </li>
                ))}
              </ol>
            </>
          ))}
          {tab === 'versions' && (versions.length === 0 ? <p className="text-sm text-slate-500">Todavía no se publicó.</p> : (
            <ul className="divide-y divide-slate-100 text-sm">
              {versions.map((v) => (
                <li key={v.versionNumber} className="flex flex-wrap items-center justify-between gap-2 py-2">
                  <div>
                    <p className="font-medium">Versión {v.versionNumber}{v.changeSummary && <span className="font-normal text-slate-600"> — {v.changeSummary}</span>}</p>
                    <p className="text-xs text-slate-500">{formatDateTime(v.publishedAt)}{v.publishedBy && ` · ${v.publishedBy}`}</p>
                  </div>
                  <button className="text-sm font-medium link" onClick={() => setDialog({ kind: 'version', n: v.versionNumber })}>Ver</button>
                </li>
              ))}
            </ul>
          ))}
        </div>
      </Card>

      {dialog?.kind === 'shift' && (
        <ShiftDialog employees={data.employees} candidates={data.candidates} shiftTypes={data.shiftTypes} shift={dialog.shift} published={published} opening={data}
                     initial={{ membershipId: dialog.membershipId, workDate: dialog.workDate }}
                     onSave={(input) => saveShift(input, dialog.shift)}
                     onDelete={dialog.shift ? async () => { await schedulesApi.deleteShift(id, dialog.shift!.id); await reload() } : undefined}
                     onAbsence={dialog.shift?.membershipId != null && !dialog.shift.dayOff ? () => setAbsent(dialog.shift!) : undefined}
                     onClose={() => setDialog(null)} history={dialog.shift ? changeIndex.byShift.get(dialog.shift.id) : undefined} />
      )}
      {absent && (
        <AbsenceDialog person={{ id: absent.membershipId!, name: absent.employeeName ?? '' }} day={absent.workDate} onDone={reload}
                       onClose={() => { setAbsent(null); setDialog(null) }} />
      )}
      {dialog?.kind === 'copy' && (
        <CopyDialog defaultDate={view === 'week' ? week : first} year={schedule.year} month={schedule.month}
                    branchId={schedule.branchId} branches={branches.filter((b) => b.active || b.id === schedule.branchId)}
                    onCopy={async (a, b, c, src) => { const r = await schedulesApi.copy(id, a, b, c, src); await reload(); return r }}
                    onClose={() => setDialog(null)} />
      )}
      {dialog?.kind === 'publish' && (
        <PublishDialog published={published} empty={!published && data.shifts.length === 0} errors={counts.ERROR} warnings={counts.WARNING}
                       onPublish={async (summary) => {
                         const v = await schedulesApi.publish(id, summary)
                         await Promise.all([reload(), loadVersions()])
                         setMessage({ ok: true, text: `Versión ${v.versionNumber} publicada. Se notificó al personal.` })
                       }}
                       onClose={() => setDialog(null)} />
      )}
      {dialog?.kind === 'version' && <VersionDialog scheduleId={id} n={dialog.n} data={data} onClose={() => setDialog(null)} />}
    </div>
  )
}

function PublishDialog({ published, empty, errors, warnings, onPublish, onClose }: {
  published: boolean; empty: boolean; errors: number; warnings: number; onPublish: (summary: string) => Promise<void>; onClose: () => void
}) {
  const [summary, setSummary] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  async function go() {
    setBusy(true)
    try {
      await onPublish(summary)
      onClose()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'No se pudo conectar con el servidor.')
      setBusy(false)
    }
  }

  if (empty) {
    return (
      <Modal title="Publicar calendario" onClose={onClose}>
        <InfoNote>Este horario todavía no tiene turnos. Cargá al menos uno y después publicalo.</InfoNote>
      </Modal>
    )
  }
  return (
    <Modal title={published ? 'Publicar nueva versión' : 'Publicar calendario'} onClose={onClose}>
      <div className="space-y-4 text-sm">
        {error && <Alert>{error}</Alert>}
        <p>El personal de la sucursal (y quien tenga turnos en ella) podrá ver el calendario y recibirá una notificación. Se guarda una copia de esta versión en el historial.</p>
        {(errors > 0 || warnings > 0) && (
          <p className="rounded-lg bg-amber-50 px-3 py-2 text-amber-900">Hay {errors} errores y {warnings} advertencias de planificación. Podés publicar igual.</p>
        )}
        <div className="space-y-1">
          <label htmlFor="summary" className="block font-medium text-slate-700">Nota para el personal (opcional)</label>
          <textarea id="summary" rows={2} maxLength={500} value={summary} onChange={(e) => setSummary(e.target.value)}
                    className="block w-full rounded-lg border border-slate-300 px-3 py-2" />
        </div>
        <Button onClick={go} disabled={busy}>{busy ? 'Publicando…' : 'Publicar'}</Button>
      </div>
    </Modal>
  )
}

function VersionDialog({ scheduleId, n, data, onClose }: { scheduleId: number; n: number; data: ScheduleDetail; onClose: () => void }) {
  const [shifts, setShifts] = useState<Shift[] | null>(null)
  useEffect(() => {
    schedulesApi.version(scheduleId, n).then((v) => setShifts(v.shifts)).catch(() => setShifts([]))
  }, [scheduleId, n])
  const days = daysOfMonth(data.schedule.year, data.schedule.month)
  const members = new Set(shifts?.map((s) => s.membershipId))
  return (
    <Modal title={`Versión ${n}`} onClose={onClose} wide>
      {!shifts ? <p className="text-slate-500">Cargando…</p> : (
        <ScheduleGrid days={days} shifts={shifts} shiftTypes={data.shiftTypes} issues={[]} editable={false}
                      employees={data.employees.filter((e) => members.has(e.membershipId))} />
      )}
    </Modal>
  )
}

/** Horario del local en lo que se ve: un renglón; si cambia en el medio (temporada, festivo, cierre), el detalle se abre aparte. */
function OpeningLine({ summary, defined, onChange }: { summary: string | null; defined: boolean; onChange: () => void }) {
  const parts = summary?.split(' · ') ?? []
  const change = <button type="button" onClick={onChange} className="link">{defined ? 'Cambiar' : 'Definirlo'}</button>
  if (parts.length < 2) return <p className="text-sm text-slate-600">{summary ? `Local abierto: ${summary}.` : 'Sin horario de apertura: se puede cargar cualquier turno.'} {change}</p>
  return (
    <div className="flex flex-wrap items-start gap-x-3 text-sm text-slate-600">
      <details>
        <summary className="cursor-pointer">El horario del local cambia en estas fechas: <span className="link">ver</span></summary>
        <ul className="mt-1 list-disc pl-8">{parts.map((p) => <li key={p}>{p}</li>)}</ul>
      </details>
      {change}
    </div>
  )
}
