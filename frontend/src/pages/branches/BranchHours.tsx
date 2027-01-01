import { useEffect, useRef, useState, type FormEvent } from 'react'
import { confirmAction } from '../../components/confirm'
import { Icon } from '../../components/dashboard/icons'
import { Alert, Button, Card, Field, Modal, Notice } from '../../components/ui'
import { ApiError } from '../../services/api'
import { branchesApi } from '../../services/branches'
import type { Branch, OpeningHours, OpeningPlan, OpeningSeason, OpeningTemplate, OpeningWeek } from '../../types/branch'
import { monthName } from '../../utils/dates'
import { daysInMonth, monthDay, weekSummary } from '../../utils/openingHours'

const DAYS = ['Lunes', 'Martes', 'Miércoles', 'Jueves', 'Viernes', 'Sábado', 'Domingo']
const allDays = (open: string, close: string): OpeningWeek => DAYS.map(() => ({ open, close }))
const START: OpeningPlan = { week: allDays('09:00', '21:00'), seasons: [] }
const same = (a: unknown, b: unknown) => JSON.stringify(a) === JSON.stringify(b)
const errorText = (err: unknown) => (err instanceof ApiError ? err.message : 'No se pudo conectar con el servidor.')
const secondary = 'inline-flex items-center justify-center rounded-lg border border-slate-300 bg-surface px-3 py-2 text-sm font-medium hover:bg-slate-50 disabled:opacity-50 max-sm:min-h-11'
const control = 'rounded-lg border border-slate-300 bg-surface px-2 py-2 text-sm max-sm:min-h-11'

/** Horario de apertura y cierre de la sucursal: semana habitual, temporadas, predefinidos y copia a otras sucursales. */
export default function BranchHours({ branch, onSaved }: { branch: Branch; onSaved: () => Promise<unknown> }) {
  const [plan, setPlan] = useState<OpeningPlan>(branch.openingHours ?? START)
  const [branches, setBranches] = useState<Branch[]>([])
  const [templates, setTemplates] = useState<OpeningTemplate[]>([])
  const [message, setMessage] = useState<{ ok: boolean; text: string } | null>(null)
  const [dialog, setDialog] = useState<'copy' | 'template' | null>(null)
  const [busy, setBusy] = useState(false)
  const top = useRef<HTMLDivElement>(null)

  const loadTemplates = () => branchesApi.openingTemplates().then(setTemplates)
  useEffect(() => {
    loadTemplates().catch(() => setMessage({ ok: false, text: 'No se pudieron cargar los horarios predefinidos.' }))
    branchesApi.list().then(setBranches).catch(() => {})
  }, [])

  const others = branches.filter((b) => b.id !== branch.id && b.active)
  const sources = branches.filter((b) => b.id !== branch.id && b.openingHours)
  const dirty = !same(plan, branch.openingHours)

  const tell = (ok: boolean, text: string) => {
    setMessage({ ok, text })
    top.current?.scrollIntoView({ behavior: 'smooth', block: 'nearest' })
  }

  /** Revisión rápida antes de enviar; el servidor vuelve a validar. */
  function problem(): string | null {
    const weeks: [string, OpeningWeek][] = [['El horario habitual', plan.week], ...plan.seasons.map((s): [string, OpeningWeek] => [`«${s.name || 'Temporada'}»`, s.week])]
    for (const [what, w] of weeks) if (w.some((h) => h && (!h.open || !h.close))) return `${what}: completá la hora de apertura y la de cierre.`
    if (plan.seasons.some((s) => !s.name.trim())) return 'Poné un nombre a cada temporada.'
    return null
  }

  async function save(ids: number[], next: OpeningPlan | null, text: string) {
    setBusy(true)
    setMessage(null)
    try {
      await branchesApi.setOpeningHours(ids, next)
      await onSaved()
      branchesApi.list().then(setBranches).catch(() => {})
      if (!next) setPlan(START)
      tell(true, text)
    } catch (err) {
      tell(false, errorText(err))
    } finally {
      setBusy(false)
    }
  }

  function submit() {
    const bad = problem()
    if (bad) return tell(false, bad)
    save([branch.id], plan, 'Horario guardado. Los turnos nuevos tienen que entrar en este horario; los ya cargados que queden afuera se ven en «Alertas».')
  }

  function openDialog(d: 'copy' | 'template') {
    const bad = problem()
    if (bad) return tell(false, bad)
    setDialog(d)
  }

  async function load(next: OpeningPlan, name: string) {
    if (branch.openingHours && dirty && !(await confirmAction({ title: `¿Cargar «${name}»?`, text: 'Reemplaza los cambios que todavía no guardaste.', action: 'Cargar' }))) return
    setPlan(next)
    tell(true, `Se cargó «${name}». Revisalo y tocá «Guardar horario» para que valga en ${branch.name}.`)
  }

  const setSeason = (i: number, change: Partial<OpeningSeason>) =>
    setPlan({ ...plan, seasons: plan.seasons.map((s, n) => (n === i ? { ...s, ...change } : s)) })

  function addSeason() {
    const first = plan.seasons.length === 0
    setPlan({ ...plan, seasons: [...plan.seasons, first
      ? { name: 'Verano', from: '12-21', to: '03-20', week: allDays('09:00', '01:00') }
      : { name: '', from: '07-01', to: '07-31', week: plan.week }] })
  }

  return (
    <div className="space-y-4" ref={top}>
      {message && <Notice ok={message.ok}>{message.text}</Notice>}
      {!branch.openingHours && (
        <p className="text-sm text-slate-600">
          {branch.name} todavía no tiene horario: se puede cargar cualquier turno. Definilo acá y guardalo, o cargá uno predefinido o de otra sucursal.
        </p>
      )}

      {(templates.length > 0 || sources.length > 0) && (
        <div className="flex flex-wrap items-center gap-2 text-sm">
          <label htmlFor="hours-source" className="font-medium text-slate-700">Cargar un horario</label>
          <select id="hours-source" value="" className={`${control} max-w-full`}
                  onChange={(e) => {
                    const [kind, id] = e.target.value.split(':')
                    if (kind === 't') { const t = templates.find((x) => x.id === Number(id)); if (t) load(t.plan, t.name) }
                    else { const b = sources.find((x) => x.id === Number(id)); if (b) load(b.openingHours!, b.name) }
                  }}>
            <option value="" disabled>Elegir…</option>
            {templates.length > 0 && <optgroup label="Predefinidos">{templates.map((t) => <option key={t.id} value={`t:${t.id}`}>{t.name}</option>)}</optgroup>}
            {sources.length > 0 && <optgroup label="De otra sucursal">{sources.map((b) => <option key={b.id} value={`b:${b.id}`}>{b.name}</option>)}</optgroup>}
          </select>
        </div>
      )}

      <Card className="space-y-3">
        <div>
          <h2 className="font-semibold">Horario habitual</h2>
          <p className="text-sm text-slate-600">Vale todo el año, salvo en las temporadas de abajo.</p>
        </div>
        <WeekEditor id="base" week={plan.week} onChange={(week) => setPlan({ ...plan, week })} />
      </Card>

      {plan.seasons.map((s, i) => (
        <Card key={i} className="space-y-3">
          <div className="flex flex-wrap items-end justify-between gap-3">
            <div className="w-full sm:w-64">
              <Field label="Nombre de la temporada" name={`season-${i}`} value={s.name} maxLength={60} placeholder="Ej.: Vacaciones de invierno"
                     onChange={(e) => setSeason(i, { name: e.target.value })} />
            </div>
            <button type="button" onClick={() => setPlan({ ...plan, seasons: plan.seasons.filter((_, n) => n !== i) })}
                    className="flex items-center gap-1.5 text-sm font-medium text-red-700 hover:underline max-sm:min-h-11">
              <Icon name="trash" className="h-4 w-4" />Quitar temporada
            </button>
          </div>
          <div className="flex flex-wrap items-center gap-x-4 gap-y-2 text-sm">
            <MonthDayPicker label="Desde el" value={s.from} onChange={(from) => setSeason(i, { from })} />
            <MonthDayPicker label="hasta el" value={s.to} onChange={(to) => setSeason(i, { to })} />
            <span className="text-slate-600">inclusive, todos los años</span>
          </div>
          <WeekEditor id={`s${i}`} week={s.week} onChange={(week) => setSeason(i, { week })} />
        </Card>
      ))}

      <div>
        <button type="button" onClick={addSeason} disabled={plan.seasons.length >= 20} className={secondary}>
          {plan.seasons.length === 0 ? 'Agregar temporada de verano' : 'Agregar otra temporada'}
        </button>
        {plan.seasons.length > 1 && <p className="mt-2 text-sm text-slate-600">Si dos temporadas se pisan, vale la más corta. Sirve para fechas especiales: una temporada de un solo día.</p>}
      </div>

      <div className="flex flex-wrap items-center gap-2 border-t border-slate-200 pt-4">
        <Button type="button" onClick={submit} disabled={busy || !dirty}>{busy ? 'Guardando…' : 'Guardar horario'}</Button>
        {others.length > 0 && <button type="button" onClick={() => openDialog('copy')} disabled={busy} className={secondary}>Copiar a otras sucursales</button>}
        <button type="button" onClick={() => openDialog('template')} disabled={busy} className={secondary}>Guardar como predefinido</button>
        {branch.openingHours && (
          <button type="button" disabled={busy} className="flex items-center gap-1.5 px-2 text-sm font-medium text-red-700 hover:underline max-sm:min-h-11"
                  onClick={async () => {
                    if (await confirmAction({ title: `¿Quitar el horario de ${branch.name}?`, text: 'Se van a poder cargar turnos a cualquier hora.', action: 'Quitar horario' })) save([branch.id], null, 'Horario quitado.')
                  }}>
            <Icon name="trash" className="h-4 w-4" />Quitar horario
          </button>
        )}
        {dirty && branch.openingHours && <span className="text-sm text-amber-800">Hay cambios sin guardar.</span>}
      </div>

      {templates.length > 0 && (
        <Card>
          <h2 className="font-semibold">Horarios predefinidos</h2>
          <p className="text-sm text-slate-600">Sirven para cualquier sucursal. Cambiar o borrar uno no toca las sucursales que ya lo usaron.</p>
          <ul className="mt-2 divide-y divide-slate-100">
            {templates.map((t) => (
              <li key={t.id} className="flex flex-wrap items-center justify-between gap-x-4 gap-y-1 py-3 text-sm">
                <div className="min-w-0">
                  <p className="font-medium">{t.name}</p>
                  <p className="text-slate-600">{t.summary}</p>
                </div>
                <div className="flex items-center gap-4">
                  <button type="button" className="font-medium link" onClick={() => load(t.plan, t.name)}>Cargar</button>
                  <button type="button" aria-label={`Borrar ${t.name}`} className="flex items-center gap-1.5 font-medium text-red-700 hover:underline max-sm:min-h-11"
                          onClick={async () => {
                            if (!(await confirmAction({ title: `¿Borrar «${t.name}»?`, text: 'Las sucursales que lo usaron conservan su horario.', action: 'Borrar' }))) return
                            try { await branchesApi.deleteOpeningTemplate(t.id); await loadTemplates() } catch (err) { tell(false, errorText(err)) }
                          }}>
                    <Icon name="trash" className="h-4 w-4" />Borrar
                  </button>
                </div>
              </li>
            ))}
          </ul>
        </Card>
      )}

      {dialog === 'copy' && (
        <CopyHoursDialog branch={branch} others={others} onClose={() => setDialog(null)}
                         onCopy={async (ids) => {
                           setDialog(null)
                           await save([branch.id, ...ids], plan, `Horario guardado en ${branch.name} y copiado a ${ids.length === 1 ? others.find((b) => b.id === ids[0])?.name : `${ids.length} sucursales`}.`)
                         }} />
      )}
      {dialog === 'template' && (
        <TemplateDialog templates={templates} plan={plan} onClose={() => setDialog(null)}
                        onDone={async (name) => { setDialog(null); await loadTemplates().catch(() => {}); tell(true, `«${name}» quedó guardado como predefinido.`) }} />
      )}
    </div>
  )
}

/** Una semana: un solo horario para todos los días, o uno por día (con días cerrados). */
function WeekEditor({ id, week, onChange }: { id: string; week: OpeningWeek; onChange: (w: OpeningWeek) => void }) {
  const uniform = week.every((h) => h && same(h, week[0]))
  const [perDay, setPerDay] = useState(!uniform)
  const byDay = perDay || !uniform
  const first = week.find((h) => h) ?? { open: '09:00', close: '21:00' }
  const set = (i: number, h: OpeningHours | null) => onChange(week.map((x, n) => (n === i ? h : x)))

  return (
    <div className="space-y-3">
      <label className="flex items-center gap-2 text-sm max-sm:min-h-11">
        <input type="checkbox" checked={!byDay}
               onChange={(e) => { setPerDay(!e.target.checked); if (e.target.checked) onChange(week.map(() => first)) }} />
        El mismo horario todos los días
      </label>
      {!byDay ? <HoursInputs id={id} day="todos los días" hours={first} onChange={(h) => onChange(week.map(() => h))} /> : (
        <ul className="divide-y divide-slate-100">
          {week.map((h, i) => (
            <li key={i} className="flex flex-wrap items-center gap-x-4 gap-y-1 py-2">
              <label className="flex w-32 items-center gap-2 text-sm font-medium max-sm:min-h-11">
                <input type="checkbox" checked={!!h} onChange={(e) => set(i, e.target.checked ? first : null)} />{DAYS[i]}
              </label>
              {h ? <HoursInputs id={`${id}-${i}`} day={DAYS[i]} hours={h} onChange={(x) => set(i, x)} /> : <span className="text-sm text-slate-600">Cerrado</span>}
            </li>
          ))}
        </ul>
      )}
    </div>
  )
}

function HoursInputs({ id, day, hours, onChange }: { id: string; day: string; hours: OpeningHours; onChange: (h: OpeningHours) => void }) {
  const note = !hours.open || !hours.close ? null : hours.open === hours.close ? 'Abierto las 24 horas' : hours.close < hours.open ? 'Cierra al día siguiente' : null
  return (
    <div className="flex flex-wrap items-center gap-2 text-sm">
      <label htmlFor={`${id}-open`}>Abre</label>
      <input id={`${id}-open`} type="time" value={hours.open} aria-label={`Abre, ${day}`} className={control} onChange={(e) => onChange({ ...hours, open: e.target.value })} />
      <label htmlFor={`${id}-close`}>Cierra</label>
      <input id={`${id}-close`} type="time" value={hours.close} aria-label={`Cierra, ${day}`} className={control} onChange={(e) => onChange({ ...hours, close: e.target.value })} />
      {note && <span className="text-slate-600">{note}</span>}
    </div>
  )
}

function MonthDayPicker({ label, value, onChange }: { label: string; value: string; onChange: (v: string) => void }) {
  const month = Number(value.slice(0, 2)), day = Number(value.slice(3))
  return (
    <span className="flex items-center gap-2">
      {label}
      <select aria-label={`${label}: día`} value={day} className={control} onChange={(e) => onChange(monthDay(month, Number(e.target.value)))}>
        {Array.from({ length: daysInMonth(month) }, (_, i) => <option key={i} value={i + 1}>{i + 1}</option>)}
      </select>
      de
      <select aria-label={`${label}: mes`} value={month} className={control}
              onChange={(e) => { const m = Number(e.target.value); onChange(monthDay(m, Math.min(day, daysInMonth(m)))) }}>
        {Array.from({ length: 12 }, (_, i) => <option key={i} value={i + 1}>{monthName(i + 1)}</option>)}
      </select>
    </span>
  )
}

function CopyHoursDialog({ branch, others, onCopy, onClose }: { branch: Branch; others: Branch[]; onCopy: (ids: number[]) => void; onClose: () => void }) {
  const [ids, setIds] = useState<number[]>([])
  const all = ids.length === others.length
  return (
    <Modal title="Copiar a otras sucursales" onClose={onClose}>
      <div className="space-y-3 text-sm">
        <p className="text-slate-600">Se guarda en {branch.name} y reemplaza el horario de apertura de las que elijas, con sus temporadas.</p>
        {others.length > 1 && (
          <label className="flex items-center gap-2 font-medium max-sm:min-h-11">
            <input type="checkbox" checked={all} onChange={() => setIds(all ? [] : others.map((b) => b.id))} />Todas
          </label>
        )}
        <ul className="divide-y divide-slate-100 border-y border-slate-100">
          {others.map((b) => (
            <li key={b.id}>
              <label className="flex items-start gap-2 py-2.5">
                <input type="checkbox" className="mt-1" checked={ids.includes(b.id)} onChange={(e) => setIds(e.target.checked ? [...ids, b.id] : ids.filter((x) => x !== b.id))} />
                <span><span className="font-medium">{b.name}</span>
                  <span className="block text-slate-600">{b.openingHours ? `Ahora: ${weekSummary(b.openingHours.week)}` : 'Sin horario'}</span></span>
              </label>
            </li>
          ))}
        </ul>
        <Button type="button" disabled={ids.length === 0} onClick={() => onCopy(ids)}>Copiar horario</Button>
      </div>
    </Modal>
  )
}

/** Guarda el horario en pantalla con un nombre; con el nombre de uno que ya existe, lo reemplaza. */
function TemplateDialog({ templates, plan, onDone, onClose }: { templates: OpeningTemplate[]; plan: OpeningPlan; onDone: (name: string) => void; onClose: () => void }) {
  const [name, setName] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const existing = templates.find((t) => t.name.toLowerCase() === name.trim().toLowerCase())

  async function submit(e: FormEvent) {
    e.preventDefault()
    if (!name.trim()) return setError('Poné un nombre.')
    setBusy(true)
    setError(null)
    try {
      await branchesApi.saveOpeningTemplate(existing?.id ?? null, name.trim(), plan)
      onDone(name.trim())
    } catch (err) {
      setError(errorText(err))
      setBusy(false)
    }
  }

  return (
    <Modal title="Guardar como predefinido" onClose={onClose}>
      <form onSubmit={submit} className="space-y-4" noValidate>
        {error && <Alert>{error}</Alert>}
        <Field label="Nombre" name="templateName" value={name} maxLength={80} autoFocus placeholder="Ej.: Locales del centro" onChange={(e) => setName(e.target.value)} />
        {existing && <p className="text-sm text-amber-800">Ya existe «{existing.name}»: se reemplaza con el horario en pantalla.</p>}
        <Button type="submit" disabled={busy}>{busy ? 'Guardando…' : existing ? 'Reemplazar' : 'Guardar'}</Button>
      </form>
    </Modal>
  )
}
