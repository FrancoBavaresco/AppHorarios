import { useEffect, useState, type FormEvent } from 'react'
import { Link } from 'react-router-dom'
import { branchesApi } from '../../services/branches'
import type { Branch, SpecialHours, SpecialHoursInput } from '../../types/branch'
import { datesLabel, weekSummary } from '../../utils/openingHours'
import { confirmAction } from '../confirm'
import { Icon } from '../dashboard/icons'
import { Alert, Button, Card, Field, Modal } from '../ui'
import { allDays, errorText, HoursInputs, MonthDayPicker, secondaryButton, WeekEditor } from './PlanEditor'

const NEW_HOLIDAY: SpecialHoursInput = {
  name: 'Nochebuena y Fin de Año', kind: 'HOLIDAY', week: allDays('09:00', '18:00'), branchIds: null,
  dates: [{ from: '12-24', to: '12-24' }, { from: '12-31', to: '12-31' }],
}
const NEW_SEASON: SpecialHoursInput = { name: 'Verano', kind: 'SEASON', week: allDays('09:00', '01:00'), branchIds: null, dates: [{ from: '12-21', to: '03-20' }] }

/** Temporadas y días festivos de la empresa: se crean una vez y rigen en todas las sucursales o en las elegidas. */
export default function SpecialHoursCard() {
  const [list, setList] = useState<SpecialHours[] | null>(null)
  const [branches, setBranches] = useState<Branch[]>([])
  const [editing, setEditing] = useState<{ id?: number; input: SpecialHoursInput } | null>(null)
  const [error, setError] = useState<string | null>(null)

  const load = () => branchesApi.specialHours().then(setList)
  useEffect(() => {
    load().catch(() => setError('No se pudieron cargar las temporadas y los festivos.'))
    branchesApi.list().then((all) => setBranches(all.filter((b) => b.active))).catch(() => {})
  }, [])

  // El ejemplo precargado solo sirve la primera vez
  const fresh = (input: SpecialHoursInput) => (list?.some((x) => x.name.toLowerCase() === input.name.toLowerCase())
    ? { ...input, name: '', dates: input.kind === 'HOLIDAY' ? [{ from: '01-01', to: '01-01' }] : [{ from: '07-01', to: '07-31' }] } : input)
  const where = (x: SpecialHours) => (x.branchIds == null ? 'Todas las sucursales' : branches.filter((b) => x.branchIds!.includes(b.id)).map((b) => b.name).join(', ') || 'Ninguna sucursal activa')
  const missing = branches.filter((b) => !b.openingHours)

  return (
    <Card>
      <div className="mb-2 flex flex-wrap items-center justify-between gap-3">
        <h2 className="font-semibold">Temporadas y días festivos</h2>
        <div className="flex flex-wrap gap-2">
          <Button onClick={() => setEditing({ input: fresh(NEW_HOLIDAY) })}>Nuevo festivo</Button>
          <button type="button" className={secondaryButton} onClick={() => setEditing({ input: fresh(NEW_SEASON) })}>Nueva temporada</button>
        </div>
      </div>
      <p className="text-sm text-slate-600">
        El horario de apertura de esas fechas, por ejemplo el 24 y el 31 de diciembre de 9 a 18. Se repite todos los años y los turnos tienen que entrar ahí.
      </p>
      {error && <div className="mt-3"><Alert>{error}</Alert></div>}
      {!list ? !error && <p className="mt-3 text-sm text-slate-500">Cargando…</p> : list.length > 0 && (
        <ul className="mt-2 divide-y divide-slate-100 text-sm">
          {list.map((x) => (
            <li key={x.id} className="flex flex-wrap items-center justify-between gap-x-4 gap-y-1 py-3">
              <div className="min-w-0">
                <p className="font-medium">{x.name} <span className="font-normal text-slate-600">· {datesLabel(x.dates)}</span></p>
                <p className="text-slate-600">{x.kind === 'HOLIDAY' ? weekSummary(x.week).replace('todos los días ', '').replace(/^./, (c) => c.toUpperCase()) : weekSummary(x.week).replace(/^./, (c) => c.toUpperCase())} · {where(x)}</p>
              </div>
              <div className="flex items-center gap-4">
                <button type="button" aria-label={`Editar ${x.name}`} className="font-medium link" onClick={() => setEditing({ id: x.id, input: x })}>Editar</button>
                <button type="button" aria-label={`Borrar ${x.name}`} className="flex items-center gap-1.5 font-medium text-red-700 hover:underline max-sm:min-h-11"
                        onClick={async () => {
                          if (!(await confirmAction({ title: `¿Borrar «${x.name}»?`, text: 'Esas fechas vuelven al horario de cada sucursal. Los días pasados no cambian.', action: 'Borrar' }))) return
                          setError(null)
                          try { await branchesApi.deleteSpecialHours(x.id); await load() } catch (err) { setError(errorText(err)) }
                        }}>
                  <Icon name="trash" className="h-4 w-4" />Borrar
                </button>
              </div>
            </li>
          ))}
        </ul>
      )}
      {!!list?.length && missing.length > 0 && (
        <p className="mt-2 border-t border-slate-200 pt-3 text-sm text-amber-800">
          Todavía no rige donde falta el horario habitual: {missing.map((b, i) => (
            <span key={b.id}>{i > 0 && ', '}<Link to={`/branches/${b.id}?tab=hours`} className="link">{b.name}</Link></span>
          ))}.
        </p>
      )}
      {editing && <SpecialHoursDialog id={editing.id} initial={editing.input} branches={branches} onClose={() => setEditing(null)}
                                      onSaved={async () => { setEditing(null); setError(null); await load().catch(() => {}) }} />}
    </Card>
  )
}

function SpecialHoursDialog({ id, initial, branches, onSaved, onClose }: {
  id?: number; initial: SpecialHoursInput; branches: Branch[]; onSaved: () => Promise<void>; onClose: () => void
}) {
  const [input, setInput] = useState<SpecialHoursInput>({ name: initial.name, kind: initial.kind, dates: initial.dates, week: initial.week, branchIds: initial.branchIds })
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const holiday = input.kind === 'HOLIDAY'
  const hours = input.week[0]
  const ids = input.branchIds
  const setDate = (i: number, from: string, to: string) => setInput({ ...input, dates: input.dates.map((d, n) => (n === i ? { from, to } : d)) })

  async function submit(e: FormEvent) {
    e.preventDefault()
    if (!input.name.trim()) return setError('Poné un nombre.')
    if (input.week.some((h) => h && (!h.open || !h.close))) return setError('Completá la hora de apertura y la de cierre.')
    if (ids?.length === 0) return setError('Elegí al menos una sucursal.')
    setBusy(true)
    setError(null)
    try {
      await branchesApi.saveSpecialHours(id ?? null, { ...input, name: input.name.trim() })
      await onSaved()
    } catch (err) {
      setError(errorText(err))
      setBusy(false)
    }
  }

  return (
    <Modal wide title={`${id ? 'Editar' : holiday ? 'Nuevo' : 'Nueva'} ${holiday ? 'festivo' : 'temporada'}`} onClose={onClose}>
      <form onSubmit={submit} className="space-y-5 text-sm" noValidate>
        <Field label="Nombre" name="specialName" value={input.name} maxLength={60} placeholder={holiday ? 'Ej.: Día del trabajador' : 'Ej.: Vacaciones de invierno'}
               onChange={(e) => setInput({ ...input, name: e.target.value })} />

        <fieldset className="space-y-2">
          <legend className="mb-1 font-medium text-slate-700">{holiday ? 'Días' : 'Fechas'}</legend>
          {holiday ? (
            <>
              {input.dates.map((d, i) => (
                <div key={i} className="flex flex-wrap items-center gap-3">
                  <MonthDayPicker label="El" value={d.from} onChange={(v) => setDate(i, v, v)} />
                  {input.dates.length > 1 && (
                    <button type="button" aria-label={`Quitar el día ${i + 1}`} className="flex items-center gap-1.5 font-medium text-red-700 hover:underline max-sm:min-h-11"
                            onClick={() => setInput({ ...input, dates: input.dates.filter((_, n) => n !== i) })}><Icon name="trash" className="h-4 w-4" />Quitar</button>
                  )}
                </div>
              ))}
              {input.dates.length < 15 && (
                <button type="button" className={secondaryButton} onClick={() => setInput({ ...input, dates: [...input.dates, { from: '01-01', to: '01-01' }] })}>Agregar otro día</button>
              )}
            </>
          ) : (
            <div className="flex flex-wrap items-center gap-x-4 gap-y-2">
              <MonthDayPicker label="Desde el" value={input.dates[0].from} onChange={(v) => setDate(0, v, input.dates[0].to)} />
              <MonthDayPicker label="hasta el" value={input.dates[0].to} onChange={(v) => setDate(0, input.dates[0].from, v)} />
              <span className="text-slate-600">inclusive</span>
            </div>
          )}
        </fieldset>

        <fieldset className="space-y-2">
          <legend className="mb-1 font-medium text-slate-700">Horario</legend>
          {holiday ? (
            <>
              <label className="flex items-center gap-2 max-sm:min-h-11">
                <input type="checkbox" checked={!hours} onChange={(e) => setInput({ ...input, week: e.target.checked ? input.week.map(() => null) : allDays('09:00', '18:00') })} />
                Cerrado
              </label>
              {hours && <HoursInputs id="special" day="esos días" hours={hours} onChange={(h) => setInput({ ...input, week: input.week.map(() => h) })} />}
            </>
          ) : <WeekEditor id="special" week={input.week} onChange={(week) => setInput({ ...input, week })} />}
        </fieldset>

        <fieldset className="space-y-1">
          <legend className="mb-1 font-medium text-slate-700">Dónde rige</legend>
          <label className="flex items-center gap-2 max-sm:min-h-11">
            <input type="radio" name="where" checked={ids == null} onChange={() => setInput({ ...input, branchIds: null })} />Todas las sucursales
          </label>
          <label className="flex items-center gap-2 max-sm:min-h-11">
            <input type="radio" name="where" checked={ids != null} onChange={() => setInput({ ...input, branchIds: branches.map((b) => b.id) })} />Solo algunas
          </label>
          {ids && (
            <div className="space-y-1 pl-6">
              {branches.map((b) => (
                <label key={b.id} className="flex items-center gap-2 max-sm:min-h-11">
                  <input type="checkbox" checked={ids.includes(b.id)} onChange={(e) => setInput({ ...input, branchIds: e.target.checked ? [...ids, b.id] : ids.filter((x) => x !== b.id) })} />{b.name}
                </label>
              ))}
            </div>
          )}
        </fieldset>

        <p className="text-slate-600">Vale desde hoy. Si se pisa con otra temporada, vale la más corta: un festivo le gana a la temporada.</p>
        {error && <Alert>{error}</Alert>}
        <Button type="submit" disabled={busy}>{busy ? 'Guardando…' : 'Guardar'}</Button>
      </form>
    </Modal>
  )
}
