import { useCallback, useEffect, useState } from 'react'
import { confirmAction } from './confirm'
import { joinAdminApi, type JoinLink, type JoinRequestItem } from '../services/join'
import { ApiError } from '../services/api'
import type { Role } from '../types/auth'
import type { Branch } from '../types/branch'
import { formatDateTime, fullName } from '../utils/format'
import { useAuth } from '../hooks/useAuth'
import { Alert, Card } from './ui'

/**
 * Alta por link (RF-02): el encargado copia el link de la empresa o lo manda por WhatsApp; quien se registra con él
 * aparece acá para aprobarlo (eligiendo sucursal y rol) o rechazarlo.
 */
export default function JoinPanel({ branches, companyName, onApproved }: {
  branches: Branch[]
  companyName?: string
  onApproved: () => void
}) {
  const [link, setLink] = useState<JoinLink | null>(null)
  const [requests, setRequests] = useState<JoinRequestItem[]>([])
  const [error, setError] = useState<string | null>(null)
  const [copied, setCopied] = useState(false)
  const [options, setOptions] = useState(false)

  const load = useCallback(() => {
    joinAdminApi.pending().then(setRequests).catch(() => {})
  }, [])

  useEffect(() => {
    joinAdminApi.link().then(setLink).catch(() => setError('No se pudo obtener el link para sumarse.'))
    load()
  }, [load])

  const run = async (fn: () => Promise<unknown>) => {
    setError(null)
    try { await fn() } catch (e) { setError(e instanceof ApiError ? e.message : 'No se pudo conectar con el servidor.') }
  }

  async function copy() {
    if (!link) return
    await navigator.clipboard.writeText(link.url)
    setCopied(true)
    setTimeout(() => setCopied(false), 2000)
  }

  const message = link ? `Sumate${companyName ? ` a ${companyName}` : ''} en Shift Manager para ver tus turnos: ${link.url}` : ''

  return (
    <div className="space-y-4">
      {error && <Alert>{error}</Alert>}
      {requests.length > 0 && (
        <Card className="space-y-3">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <h2 className="font-semibold">Pedidos para sumarse ({requests.length})</h2>
            {requests.length > 4 && (
              <button type="button" className="text-sm link"
                      onClick={async () => {
                        if (await confirmAction({ title: `¿Rechazar los ${requests.length} pedidos?`, text: 'Si no conocés a estas personas, generá también un link nuevo en «Opciones».', action: 'Rechazar todos' })) run(async () => { await joinAdminApi.rejectAll(); load() })
                      }}>
                Rechazar todos
              </button>
            )}
          </div>
          <ul className="divide-y divide-slate-100 rounded-lg border border-amber-200 bg-amber-50/40">
            {requests.map((r) => (
              <RequestRow key={r.id} request={r} branches={branches.filter((b) => b.active)}
                          onDone={() => { load(); onApproved() }} onError={setError} />
            ))}
          </ul>
        </Card>
      )}
    <Card className="space-y-4 !p-4">
      <div className="flex flex-wrap items-center gap-3">
        <div className="min-w-0 flex-1 basis-56">
          <h2 className="font-semibold">Que se sumen con un link</h2>
          <p className="text-sm text-slate-600">{link && !link.enabled ? 'El link está desactivado: activalo en «Opciones».' : 'Cada persona se registra sola y vos aprobás su ingreso.'}</p>
        </div>
        {link && (
          <div className="flex flex-wrap items-center gap-2 text-sm">
            {link.enabled && <>
              <button type="button" onClick={copy} className="rounded-lg border border-slate-300 bg-surface px-3 py-2 font-medium hover:bg-slate-50 max-sm:min-h-11">{copied ? 'Copiado' : 'Copiar link'}</button>
              <a href={`https://wa.me/?text=${encodeURIComponent(message)}`} target="_blank" rel="noopener noreferrer"
                 className="inline-flex items-center rounded-lg bg-emerald-600 px-3 py-2 font-semibold text-white hover:bg-emerald-500 max-sm:min-h-11">Enviar por WhatsApp</a>
            </>}
            <button type="button" onClick={() => setOptions((v) => !v)} aria-expanded={options} className="px-2 py-2 font-medium link">{options ? 'Ocultar' : 'Opciones'}</button>
          </div>
        )}
      </div>
      {link && options && (
        <>
          <input readOnly value={link.url} onFocus={(e) => e.target.select()} aria-label="Link para sumarse"
                 className="w-full rounded-md border border-slate-300 bg-slate-50 px-2 py-1.5 font-mono text-xs" />
          <div className="flex flex-wrap items-center gap-x-4 gap-y-1 text-sm text-slate-600">
            <label className="flex items-center gap-1.5">
              <input type="checkbox" checked={link.enabled}
                     onChange={(e) => run(async () => setLink(await joinAdminApi.setEnabled(e.target.checked)))} />
              Link activo
            </label>
            <button type="button" className="link"
                    onClick={async () => {
                      if (await confirmAction({ title: '¿Generar un link nuevo?', text: 'El link actual va a dejar de funcionar.', action: 'Generar link nuevo' })) run(async () => setLink(await joinAdminApi.regenerate()))
                    }}>
              Generar uno nuevo
            </button>
          </div>
        </>
      )}
    </Card>
    </div>
  )
}

function RequestRow({ request: r, branches, onDone, onError }: {
  request: JoinRequestItem
  branches: Branch[]
  onDone: () => void
  onError: (m: string) => void
}) {
  const isOwner = useAuth().me?.role === 'OWNER'
  const [branchId, setBranchId] = useState<number | ''>(branches[0]?.id ?? '')
  const [role, setRole] = useState<Role>('EMPLOYEE')
  const [hours, setHours] = useState('')
  const [busy, setBusy] = useState(false)

  async function act(fn: () => Promise<unknown>) {
    setBusy(true)
    try { await fn(); onDone() } catch (e) {
      onError(e instanceof ApiError ? e.message : 'No se pudo conectar con el servidor.')
    } finally { setBusy(false) }
  }

  return (
    <li className="flex flex-wrap items-center justify-between gap-3 px-3 py-2.5 text-sm">
      <div className="min-w-0">
        <p className="font-medium">{fullName(r)}</p>
        <p className="truncate text-xs text-slate-500">
          {r.email} · {r.via === 'GOOGLE' ? 'con Google' : 'con correo'} · {formatDateTime(r.createdAt)}
        </p>
      </div>
      <div className="flex flex-wrap items-center gap-2">
        {branches.length > 1 && (
          <select value={branchId} onChange={(e) => setBranchId(Number(e.target.value))} aria-label={`Sucursal de ${fullName(r)}`}
                  className="rounded-md border border-slate-300 bg-surface px-2 py-1 text-xs">
            {branches.map((b) => <option key={b.id} value={b.id}>{b.name}</option>)}
          </select>
        )}
        <select value={role} onChange={(e) => setRole(e.target.value as Role)} aria-label={`Rol de ${fullName(r)}`}
                className="rounded-md border border-slate-300 bg-surface px-2 py-1 text-xs">
          <option value="EMPLOYEE">Empleado</option>
          {isOwner && <option value="MANAGER">Encargado</option>}
        </select>
        {role === 'EMPLOYEE' && (
          <label className="flex items-center gap-1.5 text-xs text-slate-600">
            Horas por semana
            <input type="number" inputMode="decimal" min={0} max={168} step="0.5" value={hours} placeholder="Ej. 40"
                   onChange={(e) => setHours(e.target.value)}
                   className="w-20 rounded-md border border-slate-300 bg-surface px-2 py-1 text-xs" />
          </label>
        )}
        <button type="button" disabled={busy}
                onClick={() => act(() => joinAdminApi.approve(r.id, {
                  role, branchId: branchId === '' ? undefined : branchId,
                  weeklyHours: role === 'EMPLOYEE' && hours !== '' ? Number(hours) : undefined,
                }))}
                className="rounded-md bg-indigo-600 px-3 py-1 text-xs font-semibold text-white hover:bg-indigo-500 disabled:opacity-50">
          Aprobar
        </button>
        <button type="button" disabled={busy}
                onClick={async () => { if (await confirmAction({ title: `¿Rechazar el pedido de ${fullName(r)}?`, action: 'Rechazar pedido' })) act(() => joinAdminApi.reject(r.id)) }}
                className="rounded-md border border-slate-300 bg-surface px-3 py-1 text-xs font-medium text-slate-700 hover:bg-slate-50 disabled:opacity-50">
          Rechazar
        </button>
      </div>
    </li>
  )
}
