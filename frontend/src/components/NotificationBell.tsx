import { useCallback, useEffect, useRef, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { useAuth } from '../hooks/useAuth'
import { notificationsApi } from '../services/schedules'
import type { AppNotification } from '../types/schedule'
import { manages } from '../types/auth'
import { formatDateTime } from '../utils/format'

const POLL_MS = 60_000

/** Notificaciones (RF-09): lista, contador (cada minuto) y preferencia de recibirlas también por correo. */
export default function NotificationBell({ onDark = false }: { onDark?: boolean }) {
  const { me } = useAuth()
  const navigate = useNavigate()
  const [count, setCount] = useState(0)
  const [open, setOpen] = useState(false)
  const [items, setItems] = useState<AppNotification[] | null>(null)
  const [prefs, setPrefs] = useState<{ emailNotifications: boolean; mailEnabled: boolean } | null>(null)
  const ref = useRef<HTMLDivElement>(null)

  const refresh = useCallback(() => {
    notificationsApi.unreadCount().then((r) => setCount(r.count)).catch(() => {})
  }, [])

  useEffect(() => {
    refresh()
    // Con la pestaña oculta no se consulta; al volver se actualiza enseguida
    const t = setInterval(() => { if (!document.hidden) refresh() }, POLL_MS)
    const back = () => { if (!document.hidden) refresh() }
    document.addEventListener('visibilitychange', back)
    return () => { clearInterval(t); document.removeEventListener('visibilitychange', back) }
  }, [refresh, me?.companyId])

  useEffect(() => {
    if (!open) return
    notificationsApi.list().then(setItems).catch(() => setItems([]))
    notificationsApi.preferences().then(setPrefs).catch(() => {})
    const close = (e: MouseEvent) => { if (!ref.current?.contains(e.target as Node)) setOpen(false) }
    document.addEventListener('mousedown', close)
    return () => document.removeEventListener('mousedown', close)
  }, [open])

  async function openItem(n: AppNotification) {
    if (!n.read) await notificationsApi.markRead(n.id).catch(() => {})
    setOpen(false)
    refresh()
    if (n.entityType === 'ShiftSwap') navigate('/swaps')
    else if (n.entityType === 'Overtime') navigate('/hours')
    else if (n.entityType === 'Vacation') navigate('/vacations')
    else if (n.entityType === 'Absence') navigate('/absences')
    else if (n.entityType === 'Schedule' && n.entityId) navigate(manages(me?.role) ? `/schedules/${n.entityId}` : '/my-schedule')
    else if (n.entityType === 'Shift') navigate(manages(me?.role) ? '/schedules' : '/my-schedule')
    else if (n.entityType === 'Membership' && n.entityId && manages(me?.role)) navigate(`/employees/${n.entityId}`)
    else if (n.entityType === 'JoinRequest') navigate(manages(me?.role) ? '/employees' : '/')
  }

  async function readAll() {
    await notificationsApi.markAllRead().catch(() => {})
    setItems((list) => list?.map((n) => ({ ...n, read: true })) ?? null)
    setCount(0)
  }

  return (
    <div className="relative" ref={ref}>
      <button onClick={() => setOpen(!open)} aria-label={`Notificaciones${count ? ` (${count} sin leer)` : ''}`} aria-expanded={open}
              className={`relative flex h-11 w-11 items-center justify-center rounded-md sm:h-8 sm:w-8 ${onDark ? 'text-header-text/90 hover:bg-header-text/15 hover:text-header-text' : 'text-slate-500 hover:bg-slate-100 hover:text-slate-900'}`}>
        <svg viewBox="0 0 24 24" className="h-5 w-5" fill="none" stroke="currentColor" strokeWidth="2" aria-hidden="true">
          <path d="M18 8a6 6 0 10-12 0c0 7-3 9-3 9h18s-3-2-3-9M13.7 21a2 2 0 01-3.4 0" strokeLinecap="round" strokeLinejoin="round" />
        </svg>
        {count > 0 && (
          <span className={`absolute right-1 top-1 min-w-4 sm:-right-0.5 sm:-top-0.5 rounded-full px-1 text-center text-[10px] font-bold leading-4 ${onDark ? 'bg-header-text text-header' : 'bg-red-600 text-white'}`}>
            {count > 9 ? '9+' : count}
          </span>
        )}
      </button>
      {open && (
        <div className="absolute right-0 z-40 mt-2 w-80 max-w-[90vw] text-slate-900 max-sm:fixed max-sm:inset-x-3 max-sm:top-14 max-sm:w-auto max-sm:max-w-none rounded-xl border border-slate-200 bg-surface shadow-lg">
          <div className="flex items-center justify-between border-b border-slate-100 px-4 py-2">
            <span className="text-sm font-semibold">Notificaciones</span>
            {count > 0 && <button className="text-xs link" onClick={readAll}>Marcar todas como leídas</button>}
          </div>
          <ul className="max-h-96 overflow-y-auto">
            {!items ? <li className="px-4 py-3 text-sm text-slate-500">Cargando…</li> : items.length === 0 ? (
              <li className="px-4 py-3 text-sm text-slate-500">No tenés notificaciones.</li>
            ) : items.map((n) => (
              <li key={n.id}>
                <button onClick={() => openItem(n)} className={`block w-full px-4 py-2 text-left text-sm hover:bg-slate-50 ${n.read ? 'text-slate-500' : ''}`}>
                  <span className="flex items-start gap-2">
                    {!n.read && <span className="mt-1.5 h-2 w-2 shrink-0 rounded-full bg-indigo-600" aria-label="Sin leer" />}
                    <span>
                      <span className="block font-medium">{n.title}</span>
                      {n.body && <span className="block text-xs text-slate-600">{n.body}</span>}
                      <span className="block text-xs text-slate-500">{formatDateTime(n.createdAt)}</span>
                    </span>
                  </span>
                </button>
              </li>
            ))}
          </ul>
          {prefs && (
            <label className="flex items-start gap-2 border-t border-slate-100 px-4 py-2.5 text-xs text-slate-600">
              <input type="checkbox" className="mt-0.5" checked={prefs.emailNotifications} disabled={!prefs.mailEnabled}
                     onChange={(e) => notificationsApi.setEmail(e.target.checked).then(setPrefs).catch(() => {})} />
              <span>
                Recibir estos avisos también por correo ({me?.email})
                {!prefs.mailEnabled && <span className="block text-slate-400">El envío de correos todavía no está configurado en el servidor.</span>}
              </span>
            </label>
          )}
        </div>
      )}
    </div>
  )
}
