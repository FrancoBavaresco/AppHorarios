import { useEffect, useRef, useState } from 'react'
import { confirmAction } from '../../components/confirm'
import { control, DEFAULT_PLAN, errorText, PlanEditor, planProblem, samePlan, secondaryButton, SpecialsNote, TemplateDialog } from '../../components/branch/PlanEditor'
import { Icon } from '../../components/dashboard/icons'
import { Button, Card, Modal, Notice } from '../../components/ui'
import { branchesApi } from '../../services/branches'
import type { Branch, OpeningPlan, OpeningTemplate } from '../../types/branch'
import { weekSummary } from '../../utils/openingHours'

/** Horario de apertura y cierre de la sucursal: semana habitual, temporadas, predefinidos y copia a otras sucursales. */
export default function BranchHours({ branch, onSaved }: { branch: Branch; onSaved: () => Promise<unknown> }) {
  const [plan, setPlan] = useState<OpeningPlan>(branch.openingHours ?? DEFAULT_PLAN)
  const [branches, setBranches] = useState<Branch[]>([])
  const [templates, setTemplates] = useState<OpeningTemplate[]>([])
  const [message, setMessage] = useState<{ ok: boolean; text: string } | null>(null)
  const [dialog, setDialog] = useState<'copy' | { template: OpeningTemplate | null; plan: OpeningPlan } | null>(null)
  const [busy, setBusy] = useState(false)
  const top = useRef<HTMLDivElement>(null)

  const loadTemplates = () => branchesApi.openingTemplates().then(setTemplates)
  useEffect(() => {
    loadTemplates().catch(() => setMessage({ ok: false, text: 'No se pudieron cargar los horarios predefinidos.' }))
    branchesApi.list().then(setBranches).catch(() => {})
  }, [])

  const others = branches.filter((b) => b.id !== branch.id && b.active)
  const sources = branches.filter((b) => b.id !== branch.id && b.openingHours)
  const dirty = !samePlan(plan, branch.openingHours)

  const tell = (ok: boolean, text: string) => {
    setMessage({ ok, text })
    top.current?.scrollIntoView({ behavior: 'smooth', block: 'nearest' })
  }

  async function save(ids: number[], next: OpeningPlan | null, text: string) {
    setBusy(true)
    setMessage(null)
    try {
      await branchesApi.setOpeningHours(ids, next)
      await onSaved()
      branchesApi.list().then(setBranches).catch(() => {})
      if (!next) setPlan(DEFAULT_PLAN)
      tell(true, text)
    } catch (err) {
      tell(false, errorText(err))
    } finally {
      setBusy(false)
    }
  }

  function submit() {
    const bad = planProblem(plan)
    if (bad) return tell(false, bad)
    save([branch.id], plan, 'Horario guardado: vale desde hoy y los días pasados conservan el que tenían. Los turnos próximos que queden afuera se ven en «Alertas».')
  }

  function openDialog(d: NonNullable<typeof dialog>) {
    const bad = planProblem(plan)
    if (bad) return tell(false, bad)
    setDialog(d)
  }

  async function load(next: OpeningPlan, name: string) {
    if (branch.openingHours && dirty && !(await confirmAction({ title: `¿Cargar «${name}»?`, text: 'Reemplaza los cambios que todavía no guardaste.', action: 'Cargar' }))) return
    setPlan(next)
    tell(true, `Se cargó «${name}». Revisalo y tocá «Guardar horario» para que valga en ${branch.name}.`)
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

      <PlanEditor id="branch" plan={plan} specials={branch.specialSeasons} onChange={setPlan} />
      <SpecialsNote specials={branch.specialSeasons} />

      <div className="flex flex-wrap items-center gap-2 border-t border-slate-200 pt-4">
        <Button type="button" onClick={submit} disabled={busy || !dirty}>{busy ? 'Guardando…' : 'Guardar horario'}</Button>
        {others.length > 0 && <button type="button" onClick={() => openDialog('copy')} disabled={busy} className={secondaryButton}>Copiar a otras sucursales</button>}
        <button type="button" onClick={() => openDialog({ template: null, plan })} disabled={busy} className={secondaryButton}>Guardar como predefinido</button>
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

      <Card>
          <div className="flex flex-wrap items-center justify-between gap-3">
            <h2 className="font-semibold">Horarios predefinidos</h2>
            <button type="button" className={secondaryButton} onClick={() => setDialog({ template: null, plan: DEFAULT_PLAN })}>Nuevo predefinido</button>
          </div>
          <p className="text-sm text-slate-600">Sirven para cualquier sucursal. Al editar uno elegís si también cambia en las sucursales que lo usan.</p>
          <ul className="mt-2 divide-y divide-slate-100">
            {templates.map((t) => (
              <li key={t.id} className="flex flex-wrap items-center justify-between gap-x-4 gap-y-1 py-3 text-sm">
                <div className="min-w-0">
                  <p className="font-medium">{t.name}</p>
                  <p className="text-slate-600">{t.summary}</p>
                  <UsedBy names={branches.filter((b) => b.active && samePlan(b.openingHours, t.plan)).map((b) => b.name)} />
                </div>
                <div className="flex items-center gap-4">
                  <button type="button" className="font-medium link" onClick={() => load(t.plan, t.name)}>Cargar</button>
                  <button type="button" aria-label={`Editar ${t.name}`} className="font-medium link" onClick={() => setDialog({ template: t, plan: t.plan })}>Editar</button>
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

      {dialog === 'copy' && (
        <CopyHoursDialog branch={branch} others={others} onClose={() => setDialog(null)}
                         onCopy={async (ids) => {
                           setDialog(null)
                           await save([branch.id, ...ids], plan, `Horario guardado en ${branch.name} y copiado a ${ids.length === 1 ? others.find((b) => b.id === ids[0])?.name : `${ids.length} sucursales`}.`)
                         }} />
      )}
      {dialog && dialog !== 'copy' && (
        <TemplateDialog template={dialog.template} initial={dialog.plan} templates={templates} branches={branches} onClose={() => setDialog(null)}
                        onDone={async (name, next, ids) => {
                          setDialog(null)
                          if (ids.includes(branch.id) && !dirty) setPlan(next)
                          await Promise.all([loadTemplates(), onSaved(), branchesApi.list().then(setBranches)]).catch(() => {})
                          tell(true, `«${name}» guardado${ids.length ? ` y actualizado en ${branches.filter((b) => ids.includes(b.id)).map((b) => b.name).join(', ')}` : ''}.`)
                        }} />
      )}
    </div>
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

function UsedBy({ names }: { names: string[] }) {
  return names.length > 0 ? <p className="text-slate-500">Lo usan: {names.join(', ')}</p> : null
}
