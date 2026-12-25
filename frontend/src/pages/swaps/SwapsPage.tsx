import { useCallback, useEffect, useState } from 'react'
import SwapCard from '../../components/SwapCard'
import SwapStartDialog from '../../components/calendar/SwapStartDialog'
import { Alert, Button } from '../../components/ui'
import { useAuth } from '../../hooks/useAuth'
import { swapsApi } from '../../services/calendar'
import { manages } from '../../types/auth'
import type { Swap } from '../../types/calendar'

type Tab = 'mine' | 'approve' | 'company'

/** RF-06 / RF-10: solicitudes propias (recibidas y enviadas) y, para encargados, aprobación e historial. */
export default function SwapsPage() {
  const { me } = useAuth()
  const isManager = manages(me?.role)
  const [tab, setTab] = useState<Tab>(isManager ? 'approve' : 'mine')
  const [mine, setMine] = useState<Swap[] | null>(null)
  const [company, setCompany] = useState<Swap[] | null>(null)
  const [proposing, setProposing] = useState(false)
  const [error, setError] = useState<string | null>(null)

  const load = useCallback(() => {
    if (!isManager) swapsApi.mine().then(setMine).catch(() => setError('No se pudieron cargar las solicitudes.'))
    if (isManager) swapsApi.all().then(setCompany).catch(() => setError('No se pudieron cargar las solicitudes.'))
  }, [isManager])
  useEffect(() => { load() }, [load])

  const toApprove = (company ?? []).filter((w) => w.canDecide)
  const received = (mine ?? []).filter((w) => w.canAccept)
  const rest = (mine ?? []).filter((w) => !w.canAccept)

  const tabs: [Tab, string][] = [
    ...(isManager ? [['approve', `Para aprobar (${toApprove.length})`] as [Tab, string]] : []),
    // el encargado no tiene horario: no propone ni recibe intercambios
    ...(isManager ? [] : [['mine', `Mis solicitudes${received.length ? ` (${received.length} para responder)` : ''}`] as [Tab, string]]),
    ...(isManager ? [['company', 'Historial de la empresa'] as [Tab, string]] : []),
  ]

  const list = (items: Swap[], empty: string) => items.length === 0
    ? <p className="text-sm text-slate-500">{empty}</p>
    : <div className="space-y-3">{items.map((w) => <SwapCard key={w.id} swap={w} onChange={load} />)}</div>

  return (
    <div className="max-w-3xl space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h1 className="text-2xl font-bold">Intercambios</h1>
        {!isManager && <Button onClick={() => setProposing(true)}>Proponer un intercambio</Button>}
      </div>
      {error && <Alert>{error}</Alert>}
      {tabs.length > 1 && (
        <div className="flex gap-1 overflow-x-auto border-b border-slate-200 text-sm" role="tablist">
          {tabs.map(([k, label]) => (
            <button key={k} role="tab" aria-selected={tab === k} onClick={() => setTab(k)}
                    className={`whitespace-nowrap px-4 py-2.5 font-medium ${tab === k ? 'border-b-2 border-indigo-600 text-indigo-700' : 'text-slate-500'}`}>
              {label}
            </button>
          ))}
        </div>
      )}
      {tab === 'approve' && (company ? list(toApprove, 'No hay intercambios esperando aprobación.') : <p className="text-slate-500">Cargando…</p>)}
      {tab === 'company' && (company ? list(company, 'Todavía no hubo solicitudes.') : <p className="text-slate-500">Cargando…</p>)}
      {tab === 'mine' && (!mine ? <p className="text-slate-500">Cargando…</p> : (
        <div className="space-y-6">
          {received.length > 0 && (
            <section className="space-y-2">
              <h2 className="font-semibold">Te proponen</h2>
              {list(received, '')}
            </section>
          )}
          <section className="space-y-2">
            {received.length > 0 && <h2 className="font-semibold">Enviadas e historial</h2>}
            {list(rest, 'No tenés solicitudes. Tocá «Proponer un intercambio» y elegí cuál de tus turnos querés cambiar.')}
          </section>
        </div>
      ))}
      {proposing && <SwapStartDialog onDone={load} onClose={() => setProposing(false)} />}
      <p className="text-xs text-slate-500">
        Flujo: vos proponés → tu compañero acepta o rechaza → el encargado aprueba o rechaza → si se aprueba, los turnos se intercambian
        y les llega un aviso a ambos. Podés cancelar mientras esté pendiente.
      </p>
    </div>
  )
}
