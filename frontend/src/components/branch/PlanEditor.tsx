import { useState, type FormEvent } from 'react'
import { Link } from 'react-router-dom'
import { ApiError } from '../../services/api'
import { branchesApi } from '../../services/branches'
import type { Branch, OpeningHours, OpeningPlan, OpeningSeason, OpeningTemplate, OpeningWeek } from '../../types/branch'
import { monthName, todayIso } from '../../utils/dates'
import { datesLabel, daysInMonth, monthDay, openingOn, weekSummary, withSpecials } from '../../utils/openingHours'
import { Icon } from '../dashboard/icons'
import { Alert, Button, Field, Modal } from '../ui'

const DAYS = ['Lunes', 'Martes', 'Miércoles', 'Jueves', 'Viernes', 'Sábado', 'Domingo']
export const allDays = (open: string, close: string): OpeningWeek => DAYS.map(() => ({ open, close }))
export const DEFAULT_PLAN: OpeningPlan = { week: allDays('09:00', '21:00'), seasons: [] }
export const samePlan = (a: unknown, b: unknown) => JSON.stringify(a) === JSON.stringify(b)
export const errorText = (err: unknown) => (err instanceof ApiError ? err.message : 'No se pudo conectar con el servidor.')
export const secondaryButton = 'inline-flex items-center justify-center rounded-lg border border-slate-300 bg-surface px-3 py-2 text-sm font-medium hover:bg-slate-50 disabled:opacity-50 max-sm:min-h-11'
export const control = 'rounded-lg border border-slate-300 bg-surface px-2 py-2 text-sm max-sm:min-h-11'

/** Revisión rápida antes de enviar; el servidor vuelve a validar. */
export function planProblem(plan: OpeningPlan): string | null {
  const weeks: [string, OpeningWeek][] = [['El horario habitual', plan.week], ...plan.seasons.map((s): [string, OpeningWeek] => [`«${s.name || 'Temporada'}»`, s.week])]
  for (const [what, w] of weeks) if (w.some((h) => h && (!h.open || !h.close))) return `${what}: completá la hora de apertura y la de cierre.`
  if (plan.seasons.some((s) => !s.name.trim())) return 'Poné un nombre a cada temporada.'
  return null
}

/** Horario habitual y temporadas. Lo usan la sucursal, los predefinidos y la planilla. */
export function PlanEditor({ id, plan, specials, onChange }: { id: string; plan: OpeningPlan; specials?: OpeningSeason[]; onChange: (p: OpeningPlan) => void }) {
  const box = 'space-y-3 rounded-xl border border-slate-200 bg-surface p-4 shadow-sm sm:p-6'
  const current = openingOn(withSpecials(plan, specials), todayIso())?.week ?? plan.week // el horario que rige hoy, para no editar el equivocado
  const setSeason = (i: number, change: Partial<OpeningSeason>) =>
    onChange({ ...plan, seasons: plan.seasons.map((s, n) => (n === i ? { ...s, ...change } : s)) })

  function addSeason() {
    const first = plan.seasons.length === 0
    onChange({ ...plan, seasons: [...plan.seasons, first
      ? { name: 'Verano', from: '12-21', to: '03-20', week: allDays('09:00', '01:00') }
      : { name: '', from: '07-01', to: '07-31', week: [...plan.week] }] })
  }

  return (
    <div className="space-y-4">
      <section className={box}>
        <div>
          <h3 className="flex flex-wrap items-center gap-2 font-semibold">Horario habitual{current === plan.week && <Current />}</h3>
          <p className="text-sm text-slate-600">Vale todo el año, salvo en las temporadas.</p>
        </div>
        <WeekEditor id={`${id}-base`} week={plan.week} onChange={(week) => onChange({ ...plan, week })} />
      </section>

      {plan.seasons.map((s, i) => (
        <section key={i} className={box}>
          <div className="flex flex-wrap items-end justify-between gap-3">
            <div className="w-full sm:w-64">
              <Field label="Nombre de la temporada" name={`${id}-season-${i}`} value={s.name} maxLength={60} placeholder="Ej.: Vacaciones de invierno"
                     onChange={(e) => setSeason(i, { name: e.target.value })} />
            </div>
            <button type="button" onClick={() => onChange({ ...plan, seasons: plan.seasons.filter((_, n) => n !== i) })}
                    className="flex items-center gap-1.5 text-sm font-medium text-red-700 hover:underline max-sm:min-h-11">
              <Icon name="trash" className="h-4 w-4" />Quitar temporada
            </button>
          </div>
          <div className="flex flex-wrap items-center gap-x-4 gap-y-2 text-sm">
            <MonthDayPicker label="Desde el" value={s.from} onChange={(from) => setSeason(i, { from })} />
            <MonthDayPicker label="hasta el" value={s.to} onChange={(to) => setSeason(i, { to })} />
            <span className="text-slate-600">inclusive, todos los años</span>
          </div>
          {current === s.week && <Current />}
          <WeekEditor id={`${id}-s${i}`} week={s.week} onChange={(week) => setSeason(i, { week })} />
        </section>
      ))}

      <div>
        <button type="button" onClick={addSeason} disabled={plan.seasons.length >= 20} className={secondaryButton}>
          {plan.seasons.length === 0 ? 'Agregar temporada de verano' : 'Agregar otra temporada'}
        </button>
        {plan.seasons.length > 1 && <p className="mt-2 text-sm text-slate-600">Si dos temporadas se pisan, vale la más corta. Sirve para fechas especiales: una temporada de un solo día.</p>}
      </div>
    </div>
  )
}

const Current = () => <span className="inline-block rounded-full bg-green-50 px-2 py-0.5 text-xs font-medium text-green-700 ring-1 ring-green-200">Vigente hoy</span>

/** Temporadas y festivos de la empresa que se suman al horario de la sucursal. */
export function SpecialsNote({ specials = [] }: { specials?: OpeningSeason[] }) {
  return (
    <p className="text-sm text-slate-600">
      {specials.length > 0 && <>Además rige: {[...new Set(specials.map((s) => s.name))].map((name) => {
        const same = specials.filter((s) => s.name === name)
        return `${name} (${datesLabel(same)}${same[0].year ? `, solo ${same[0].year}` : ''}), ${weekSummary(same[0].week).replace('todos los días ', '')}`
      }).join(' · ')}. </>}
      Las temporadas, los festivos y los días cerrados de toda la empresa se cargan en <Link to="/templates" className="link">Plantillas</Link>.
    </p>
  )
}

/** Cambiar el horario de una sucursal sin salir de donde se está (planilla). */
export function BranchHoursDialog({ branchId, branchName, initial, specials, onSaved, onClose }: {
  branchId: number; branchName: string; initial: OpeningPlan | null; specials?: OpeningSeason[]; onSaved: () => Promise<void>; onClose: () => void
}) {
  const [plan, setPlan] = useState(initial ?? DEFAULT_PLAN)
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  async function submit(e: FormEvent) {
    e.preventDefault()
    const bad = planProblem(plan)
    if (bad) return setError(bad)
    setBusy(true)
    setError(null)
    try {
      await branchesApi.setOpeningHours([branchId], plan)
      await onSaved()
    } catch (err) {
      setError(errorText(err))
      setBusy(false)
    }
  }

  return (
    <Modal wide title={`Horario de ${branchName}`} onClose={onClose}>
      <form onSubmit={submit} className="space-y-4" noValidate>
        <p className="text-sm text-slate-600">Cambia solo esta sucursal y vale desde hoy: los días pasados conservan el horario y los turnos que tenían. Los turnos de hoy en adelante que queden afuera se marcan como alerta.</p>
        <PlanEditor id="dlg" plan={plan} specials={specials} onChange={setPlan} />
        <SpecialsNote specials={specials} />
        {error && <Alert>{error}</Alert>}
        <Button type="submit" disabled={busy || samePlan(plan, initial)}>{busy ? 'Guardando…' : 'Guardar horario'}</Button>
      </form>
    </Modal>
  )
}

/**
 * Crear o editar un horario predefinido. Al editarlo se ofrecen, tildadas, las sucursales que hoy tienen ese mismo
 * horario; las que lo cambiaron por su cuenta no aparecen y no se tocan.
 */
export function TemplateDialog({ template, initial, templates, branches, onDone, onClose }: {
  /** null = nuevo */
  template: OpeningTemplate | null
  initial: OpeningPlan
  templates: OpeningTemplate[]
  branches: Branch[]
  onDone: (name: string, plan: OpeningPlan, branchIds: number[]) => void
  onClose: () => void
}) {
  const users = template ? branches.filter((b) => b.active && samePlan(b.openingHours, template.plan)) : []
  const [name, setName] = useState(template?.name ?? '')
  const [plan, setPlan] = useState(initial)
  const [ids, setIds] = useState<number[]>(users.map((b) => b.id))
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const existing = templates.find((t) => t.id !== template?.id && t.name.toLowerCase() === name.trim().toLowerCase())
  const replaces = !template && existing

  async function submit(e: FormEvent) {
    e.preventDefault()
    const bad = !name.trim() ? 'Poné un nombre.' : planProblem(plan)
    if (bad) return setError(bad)
    setBusy(true)
    setError(null)
    try {
      await branchesApi.saveOpeningTemplate(template?.id ?? existing?.id ?? null, name.trim(), plan, ids)
      onDone(name.trim(), plan, ids)
    } catch (err) {
      setError(errorText(err))
      setBusy(false)
    }
  }

  return (
    <Modal wide title={template ? 'Editar horario predefinido' : 'Nuevo horario predefinido'} onClose={onClose}>
      <form onSubmit={submit} className="space-y-4" noValidate>
        <Field label="Nombre" name="templateName" value={name} maxLength={80} autoFocus={!template} placeholder="Ej.: Locales del centro" onChange={(e) => setName(e.target.value)} />
        {replaces && <p className="text-sm text-amber-800">Ya existe «{existing.name}»: se reemplaza con este horario.</p>}
        <PlanEditor id="tpl" plan={plan} onChange={setPlan} />
        {users.length > 0 && (
          <fieldset className="text-sm">
            <legend className="font-medium">Cambiar también en las sucursales que usan este horario</legend>
            {users.map((b) => (
              <label key={b.id} className="mt-1 flex items-center gap-2 max-sm:min-h-11">
                <input type="checkbox" checked={ids.includes(b.id)} onChange={(e) => setIds(e.target.checked ? [...ids, b.id] : ids.filter((x) => x !== b.id))} />{b.name}
              </label>
            ))}
          </fieldset>
        )}
        {error && <Alert>{error}</Alert>}
        <Button type="submit" disabled={busy}>{busy ? 'Guardando…' : replaces ? 'Reemplazar' : template ? 'Guardar cambios' : 'Guardar'}</Button>
      </form>
    </Modal>
  )
}

/** Una semana: un solo horario para todos los días, o uno por día (con días cerrados). */
export function WeekEditor({ id, week, onChange }: { id: string; week: OpeningWeek; onChange: (w: OpeningWeek) => void }) {
  const uniform = week.every((h) => h && samePlan(h, week[0]))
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

export function HoursInputs({ id, day, hours, onChange }: { id: string; day: string; hours: OpeningHours; onChange: (h: OpeningHours) => void }) {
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

export function MonthDayPicker({ label, value, onChange }: { label: string; value: string; onChange: (v: string) => void }) {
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
