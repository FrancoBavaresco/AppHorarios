import { useCallback, useEffect, useState, type FormEvent } from 'react'
import VacationItem from '../../components/vacation/VacationItem'
import VacationPicker, { daysBetween, type Range } from '../../components/vacation/VacationPicker'
import { Alert, Button, Card, Field, InfoNote, Modal } from '../../components/ui'
import { useAuth } from '../../hooks/useAuth'
import { ApiError } from '../../services/api'
import { branchesApi } from '../../services/branches'
import { vacationsApi } from '../../services/vacations'
import { manages } from '../../types/auth'
import type { BranchCapacity, PeriodInput, Vacation, VacationBoard, VacationPeriod, VacationStatus } from '../../types/vacation'
import { formatDate } from '../../utils/format'

const selectCls = 'rounded-lg border border-slate-300 bg-surface px-3 py-2 text-sm'

/** Vacaciones. Empleado: pedir dentro de los períodos abiertos y ver sus pedidos. Encargado y dueño: aprobar, períodos y cupo. */
export default function VacationsPage() {
  const { me } = useAuth()
  return manages(me?.role) ? <ManagerVacations /> : <EmployeeVacations />
}

const periodLimits = (p: VacationPeriod) =>
  p.minDays && p.maxDays ? `de ${p.minDays} a ${p.maxDays} días` : p.maxDays ? `hasta ${p.maxDays} días` : p.minDays ? `al menos ${p.minDays} días` : 'sin límite de días'

// ---------------------------------------------------------------- empleado

function EmployeeVacations() {
  const [board, setBoard] = useState<VacationBoard | null>(null)
  const [mine, setMine] = useState<Vacation[]>([])
  const [periodId, setPeriodId] = useState<number | null>(null)
  const [range, setRange] = useState<Range>({ from: null, to: null })
  const [note, setNote] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [sent, setSent] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  const load = useCallback(() => {
    vacationsApi.board().then((b) => {
      setBoard(b)
      setPeriodId((cur) => (cur && b.periods.some((p) => p.id === cur) ? cur : b.periods[0]?.id ?? null))
    }).catch(() => setError('No se pudieron cargar las vacaciones.'))
    vacationsApi.mine().then(setMine).catch(() => {})
  }, [])
  useEffect(() => { load() }, [load])

  if (!board) return error ? <Alert>{error}</Alert> : <p className="text-slate-500">Cargando…</p>
  const period = board.periods.find((p) => p.id === periodId) ?? null
  const days = range.from && range.to ? daysBetween(range.from, range.to) : 0
  const tooShort = period?.minDays != null && days > 0 && days < period.minDays
  const tooLong = period?.maxDays != null && days > period.maxDays

  async function send(e: FormEvent) {
    e.preventDefault()
    if (!period || !range.from || !range.to) return
    setBusy(true)
    setError(null)
    setSent(null)
    try {
      await vacationsApi.request(period.id, range.from, range.to, note)
      setSent(`Pedido enviado: del ${formatDate(range.from)} al ${formatDate(range.to)}. Te avisamos cuando lo resuelvan.`)
      setRange({ from: null, to: null })
      setNote('')
      load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'No se pudo enviar el pedido.')
      load()
    } finally {
      setBusy(false)
    }
  }

  const open = mine.filter((v) => v.status === 'PENDING' || v.status === 'APPROVED')
  const closed = mine.filter((v) => v.status !== 'PENDING' && v.status !== 'APPROVED')

  return (
    <div className="space-y-4">
      <div>
        <h1 className="text-2xl font-bold">Vacaciones</h1>
        {board.branchName && (
          <p className="text-slate-600">
            {board.branchName} · {board.maxOnVacation === 1 ? 'una persona de vacaciones a la vez' : `hasta ${board.maxOnVacation} personas de vacaciones a la vez`}
          </p>
        )}
      </div>

      {board.periods.length === 0 ? (
        <InfoNote>Todavía no hay un período abierto para pedir vacaciones en tu sucursal. Cuando el encargado abra uno, vas a poder elegir tus días acá.</InfoNote>
      ) : (
        <Card>
          <form onSubmit={send} className="grid gap-6 lg:grid-cols-[minmax(0,1fr)_18rem]">
            <div>
              <h2 className="mb-1 text-lg font-semibold">Pedir vacaciones</h2>
              <p className="mb-3 text-sm text-slate-500">Tocá el primer día y después el último. Los días tachados ya los pidió otra persona de tu sucursal.</p>
              {board.periods.length > 1 && (
                <div className="mb-3 flex flex-wrap gap-2" role="radiogroup" aria-label="Período">
                  {board.periods.map((p) => (
                    <button key={p.id} type="button" role="radio" aria-checked={p.id === periodId}
                            onClick={() => { setPeriodId(p.id); setRange({ from: null, to: null }) }}
                            className={`rounded-full px-3 py-1.5 text-sm font-medium ring-1 ${p.id === periodId ? 'bg-indigo-600 text-white ring-indigo-600' : 'bg-surface text-slate-700 ring-slate-300 hover:bg-slate-100'}`}>
                      {p.name}
                    </button>
                  ))}
                </div>
              )}
              {period && <VacationPicker key={period.id} period={period} occupied={board.occupied} max={board.maxOnVacation} value={range} onChange={setRange} />}
            </div>

            <div className="space-y-3 lg:border-l lg:border-slate-200 lg:pl-6">
              {period && (
                <div className="rounded-lg bg-slate-50 px-3 py-2 text-sm">
                  <p className="font-semibold">{period.name}</p>
                  <p className="text-slate-600">Del {formatDate(period.startsOn)} al {formatDate(period.endsOn)}</p>
                  <p className="text-slate-600">Se piden {periodLimits(period)}, corridos.</p>
                </div>
              )}
              <div className="rounded-lg border border-slate-200 px-3 py-3">
                <p className="text-xs font-semibold uppercase tracking-wide text-slate-500">Tu elección</p>
                {range.from ? (
                  <>
                    <p className="mt-1 font-semibold">{range.to ? `Del ${formatDate(range.from)} al ${formatDate(range.to)}` : `Desde el ${formatDate(range.from)}`}</p>
                    {range.to ? <p className="text-3xl font-bold text-indigo-600">{days} <span className="text-base font-semibold">{days === 1 ? 'día' : 'días'}</span></p>
                      : <p className="text-sm text-slate-500">Ahora tocá el último día.</p>}
                  </>
                ) : <p className="mt-1 text-sm text-slate-500">Elegí los días en el calendario.</p>}
                {tooShort && <p className="mt-1 text-sm text-red-700">En este período se piden al menos {period?.minDays} días.</p>}
                {tooLong && <p className="mt-1 text-sm text-red-700">En este período se pueden pedir hasta {period?.maxDays} días.</p>}
              </div>
              <label className="block text-sm">
                <span className="font-medium text-slate-700">Comentario (opcional)</span>
                <textarea value={note} onChange={(e) => setNote(e.target.value)} maxLength={500} rows={2}
                          className="mt-1 block w-full rounded-lg border border-slate-300 bg-surface px-3 py-2 text-sm" placeholder="Por ejemplo: viaje familiar" />
              </label>
              {error && <Alert>{error}</Alert>}
              {sent && <p role="status" className="rounded-lg border border-green-200 bg-green-50 px-3 py-2 text-sm text-green-700">{sent}</p>}
              <Button type="submit" className="w-full" disabled={busy || !range.from || !range.to || tooShort || tooLong}>
                {busy ? 'Enviando…' : 'Enviar pedido'}
              </Button>
            </div>
          </form>
        </Card>
      )}

      <section className="space-y-2">
        <h2 className="text-lg font-semibold">Mis pedidos</h2>
        {mine.length === 0 ? <p className="text-sm text-slate-500">Todavía no pediste vacaciones.</p> : (
          <ul className="space-y-2">
            {[...open, ...closed].map((v) => <VacationItem key={v.id} v={v} manager={false} onChange={load} />)}
          </ul>
        )}
      </section>
    </div>
  )
}

// ---------------------------------------------------------------- encargado y dueño

type Tab = 'pending' | 'all' | 'periods'

function ManagerVacations() {
  const [tab, setTab] = useState<Tab>('pending')
  const [branches, setBranches] = useState<{ id: number; name: string }[]>([])
  const [pendingCount, setPendingCount] = useState(0)

  useEffect(() => {
    branchesApi.list().then((l) => setBranches(l.filter((b) => b.active).map((b) => ({ id: b.id, name: b.name })))).catch(() => {})
  }, [])
  const refreshCount = useCallback(() => { vacationsApi.search({ status: 'PENDING' }).then((l) => setPendingCount(l.length)).catch(() => {}) }, [])
  useEffect(() => { refreshCount() }, [refreshCount])

  const tabs: [Tab, string][] = [['pending', `Para aprobar (${pendingCount})`], ['all', 'Todas'], ['periods', 'Períodos y cupo']]
  return (
    <div className="space-y-4">
      <h1 className="text-2xl font-bold">Vacaciones</h1>
      <div className="flex gap-1 overflow-x-auto border-b border-slate-200 text-sm" role="tablist">
        {tabs.map(([k, label]) => (
          <button key={k} role="tab" aria-selected={tab === k} onClick={() => setTab(k)}
                  className={`whitespace-nowrap px-4 py-2.5 font-medium ${tab === k ? 'border-b-2 border-indigo-600 text-indigo-700' : 'text-slate-500'}`}>
            {label}
          </button>
        ))}
      </div>
      {tab === 'pending' && <RequestList fixedStatus="PENDING" branches={branches} onChange={refreshCount} goPeriods={() => setTab('periods')} />}
      {tab === 'all' && <RequestList branches={branches} onChange={refreshCount} goPeriods={() => setTab('periods')} />}
      {tab === 'periods' && <PeriodsPanel branches={branches} />}
    </div>
  )
}

function RequestList({ fixedStatus, branches, onChange, goPeriods }: {
  fixedStatus?: VacationStatus; branches: { id: number; name: string }[]; onChange: () => void; goPeriods: () => void
}) {
  const [list, setList] = useState<Vacation[] | null>(null)
  const [status, setStatus] = useState<VacationStatus | ''>('')
  const [branchId, setBranchId] = useState<number | ''>('')
  const [hasPeriods, setHasPeriods] = useState(true)

  const load = useCallback(() => {
    vacationsApi.search({ status: fixedStatus ?? (status || undefined), branchId: branchId || undefined }).then(setList).catch(() => setList([]))
  }, [fixedStatus, status, branchId])
  useEffect(() => { load() }, [load])
  useEffect(() => { vacationsApi.periods().then((p) => setHasPeriods(p.some((x) => x.active))).catch(() => {}) }, [])

  const changed = () => { load(); onChange() }
  return (
    <div className="space-y-3">
      <div className="flex flex-wrap gap-2">
        {!fixedStatus && (
          <select aria-label="Estado" value={status} onChange={(e) => setStatus(e.target.value as VacationStatus | '')} className={selectCls}>
            <option value="">Todos los estados</option>
            <option value="PENDING">Pendientes</option>
            <option value="APPROVED">Aprobadas</option>
            <option value="REJECTED">Rechazadas</option>
            <option value="CANCELLED">Canceladas</option>
          </select>
        )}
        {branches.length > 1 && (
          <select aria-label="Sucursal" value={branchId} onChange={(e) => setBranchId(e.target.value ? Number(e.target.value) : '')} className={selectCls}>
            <option value="">Todas las sucursales</option>
            {branches.map((b) => <option key={b.id} value={b.id}>{b.name}</option>)}
          </select>
        )}
      </div>
      {!hasPeriods && (
        <InfoNote action="Abrir un período" onAction={goPeriods}>
          No hay ningún período de vacaciones abierto: el personal todavía no puede pedir.
        </InfoNote>
      )}
      {list === null ? <p className="text-slate-500">Cargando…</p>
        : list.length === 0 ? <p className="text-sm text-slate-500">{fixedStatus ? 'No hay pedidos para aprobar.' : 'No hay pedidos con estos filtros.'}</p>
          : <ul className="space-y-2">{list.map((v) => <VacationItem key={v.id} v={v} manager onChange={changed} />)}</ul>}
    </div>
  )
}

function PeriodsPanel({ branches }: { branches: { id: number; name: string }[] }) {
  const [periods, setPeriods] = useState<VacationPeriod[] | null>(null)
  const [capacity, setCapacity] = useState<BranchCapacity[]>([])
  const [editing, setEditing] = useState<VacationPeriod | 'new' | null>(null)
  const [error, setError] = useState<string | null>(null)

  const load = useCallback(() => {
    vacationsApi.periods().then(setPeriods).catch(() => setPeriods([]))
    vacationsApi.capacity().then(setCapacity).catch(() => {})
  }, [])
  useEffect(() => { load() }, [load])

  async function toggle(p: VacationPeriod) {
    setError(null)
    try { await vacationsApi.setPeriodOpen(p.id, !p.active); load() } catch (err) { setError(err instanceof ApiError ? err.message : 'No se pudo cambiar el período.') }
  }

  return (
    <div className="grid gap-4 lg:grid-cols-[minmax(0,1fr)_20rem]">
      <Card>
        <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
          <div>
            <h2 className="text-lg font-semibold">Períodos</h2>
            <p className="text-sm text-slate-500">Las fechas entre las que el personal puede pedir vacaciones.</p>
          </div>
          <Button type="button" onClick={() => setEditing('new')}>Nuevo período</Button>
        </div>
        {error && <div className="mb-3"><Alert>{error}</Alert></div>}
        {periods === null ? <p className="text-slate-500">Cargando…</p> : periods.length === 0 ? (
          <InfoNote>Todavía no hay períodos. Creá uno (por ejemplo «Verano», del 1/1 al 31/3) para que el personal pueda pedir.</InfoNote>
        ) : (
          <ul className="divide-y divide-slate-100">
            {periods.map((p) => (
              <li key={p.id} className="flex flex-wrap items-center gap-x-4 gap-y-1 py-3">
                <div className="min-w-0 flex-1">
                  <p className="font-semibold">{p.name} {!p.active && <span className="ml-1 rounded-full bg-slate-100 px-2 py-0.5 text-xs font-semibold text-slate-500">Cerrado</span>}</p>
                  <p className="text-sm text-slate-600">Del {formatDate(p.startsOn)} al {formatDate(p.endsOn)} · {p.branchName ?? 'Todas las sucursales'} · {periodLimits(p)}</p>
                </div>
                <button type="button" onClick={() => setEditing(p)} className="text-sm font-medium text-indigo-600 hover:underline">Editar</button>
                <button type="button" onClick={() => toggle(p)} className="text-sm font-medium text-slate-600 hover:underline">{p.active ? 'Cerrar' : 'Reabrir'}</button>
              </li>
            ))}
          </ul>
        )}
      </Card>

      <Card>
        <h2 className="text-lg font-semibold">Cupo por sucursal</h2>
        <p className="mb-3 text-sm text-slate-500">Cuántas personas de cada sucursal pueden estar de vacaciones el mismo día. Entre sucursales distintas no hay límite.</p>
        <ul className="space-y-2">
          {capacity.map((c) => <CapacityRow key={c.branchId} c={c} onSaved={load} />)}
        </ul>
      </Card>

      {editing && <PeriodDialog period={editing === 'new' ? null : editing} branches={branches} onClose={() => setEditing(null)} onSaved={() => { setEditing(null); load() }} />}
    </div>
  )
}

function CapacityRow({ c, onSaved }: { c: BranchCapacity; onSaved: () => void }) {
  const [value, setValue] = useState(c.maxOnVacation)
  const [error, setError] = useState<string | null>(null)
  useEffect(() => setValue(c.maxOnVacation), [c.maxOnVacation])
  async function save(n: number) {
    if (n < 1 || n > 50) return
    setValue(n)
    setError(null)
    try { await vacationsApi.setCapacity(c.branchId, n); onSaved() } catch (err) { setError(err instanceof ApiError ? err.message : 'No se pudo guardar.'); setValue(c.maxOnVacation) }
  }
  return (
    <li>
      <div className="flex items-center justify-between gap-3">
        <span className="font-medium">{c.branchName}</span>
        <div className="flex items-center gap-1">
          <button type="button" aria-label={`Menos personas en ${c.branchName}`} disabled={value <= 1} onClick={() => save(value - 1)}
                  className="h-8 w-8 rounded-md border border-slate-300 text-lg leading-none disabled:opacity-30">−</button>
          <span className="w-8 text-center text-lg font-bold tabular-nums" aria-live="polite">{value}</span>
          <button type="button" aria-label={`Más personas en ${c.branchName}`} disabled={value >= 50} onClick={() => save(value + 1)}
                  className="h-8 w-8 rounded-md border border-slate-300 text-lg leading-none disabled:opacity-30">+</button>
        </div>
      </div>
      {error && <p className="text-xs text-red-700">{error}</p>}
    </li>
  )
}

function PeriodDialog({ period, branches, onClose, onSaved }: {
  period: VacationPeriod | null; branches: { id: number; name: string }[]; onClose: () => void; onSaved: () => void
}) {
  const [form, setForm] = useState<PeriodInput>(() => period
    ? { branchId: period.branchId, name: period.name, startsOn: period.startsOn, endsOn: period.endsOn, minDays: period.minDays, maxDays: period.maxDays }
    : { branchId: null, name: '', startsOn: '', endsOn: '', minDays: null, maxDays: null })
  const [errors, setErrors] = useState<Record<string, string>>({})
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const num = (v: string) => (v === '' ? null : Math.max(1, Number(v)))

  async function submit(e: FormEvent) {
    e.preventDefault()
    setBusy(true)
    setError(null)
    setErrors({})
    try {
      if (period) await vacationsApi.updatePeriod(period.id, form)
      else await vacationsApi.createPeriod(form)
      onSaved()
    } catch (err) {
      if (err instanceof ApiError) { setErrors(err.fieldErrors); setError(err.message) } else setError('No se pudo guardar.')
    } finally {
      setBusy(false)
    }
  }

  return (
    <Modal title={period ? 'Editar período' : 'Nuevo período de vacaciones'} onClose={onClose}>
      <form onSubmit={submit} className="space-y-3" noValidate>
        <Field label="Nombre" name="name" value={form.name} placeholder="Por ejemplo: Verano 2027" onChange={(e) => setForm({ ...form, name: e.target.value })} error={errors.name} required />
        <div className="grid grid-cols-2 gap-3">
          <Field label="Desde" name="startsOn" type="date" value={form.startsOn} onChange={(e) => setForm({ ...form, startsOn: e.target.value })} error={errors.startsOn} required />
          <Field label="Hasta" name="endsOn" type="date" value={form.endsOn} min={form.startsOn || undefined} onChange={(e) => setForm({ ...form, endsOn: e.target.value })} error={errors.endsOn} required />
        </div>
        {branches.length > 1 && (
          <label className="block text-sm">
            <span className="font-medium text-slate-700">Sucursal</span>
            <select value={form.branchId ?? ''} onChange={(e) => setForm({ ...form, branchId: e.target.value ? Number(e.target.value) : null })} className={`mt-1 block w-full ${selectCls}`}>
              <option value="">Todas las sucursales</option>
              {branches.map((b) => <option key={b.id} value={b.id}>{b.name}</option>)}
            </select>
          </label>
        )}
        <div className="grid grid-cols-2 gap-3">
          <Field label="Mínimo de días (opcional)" name="minDays" type="number" min={1} value={form.minDays ?? ''} onChange={(e) => setForm({ ...form, minDays: num(e.target.value) })} error={errors.minDays} />
          <Field label="Máximo de días (opcional)" name="maxDays" type="number" min={1} value={form.maxDays ?? ''} onChange={(e) => setForm({ ...form, maxDays: num(e.target.value) })} error={errors.maxDays} />
        </div>
        <p className="text-sm text-slate-600">Los días se cuentan corridos. Cambiar las fechas no afecta a los pedidos ya hechos.</p>
        {error && <Alert>{error}</Alert>}
        <div className="flex justify-end gap-2">
          <button type="button" onClick={onClose} className="rounded-lg px-4 py-2 text-sm font-medium text-slate-600 hover:bg-slate-100">Cancelar</button>
          <Button type="submit" disabled={busy || !form.name.trim() || !form.startsOn || !form.endsOn}>{busy ? 'Guardando…' : 'Guardar'}</Button>
        </div>
      </form>
    </Modal>
  )
}
