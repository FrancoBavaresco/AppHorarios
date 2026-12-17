import { useEffect, useRef, useState } from 'react'
import { api } from '../services/api'

interface GoogleId {
  initialize: (o: { client_id: string; callback: (r: { credential: string }) => void; ux_mode?: 'popup' }) => void
  renderButton: (el: HTMLElement, o: Record<string, unknown>) => void
}
declare global {
  interface Window { google?: { accounts: { id: GoogleId } } }
}

let clientIdPromise: Promise<string | null> | null = null
let scriptPromise: Promise<void> | null = null

/** ID de cliente de Google que configuró el servidor (null = «Continuar con Google» apagado). */
function googleClientId() {
  clientIdPromise ??= api<{ googleClientId: string | null }>('/auth/config')
    .then((r) => r.googleClientId)
    .catch(() => { clientIdPromise = null; return null })
  return clientIdPromise
}

function loadScript() {
  scriptPromise ??= new Promise<void>((resolve, reject) => {
    const s = document.createElement('script')
    s.src = 'https://accounts.google.com/gsi/client'
    s.async = true
    s.onload = () => resolve()
    s.onerror = () => { scriptPromise = null; reject(new Error('No se pudo cargar Google')) }
    document.head.appendChild(s)
  })
  return scriptPromise
}

/**
 * Botón oficial «Continuar con Google» (Google Identity Services). Entrega el ID token, que valida el backend.
 * No muestra nada si el servidor no tiene Google configurado.
 */
export default function GoogleButton({ onCredential, text = 'continue_with', divider }: {
  onCredential: (credential: string) => void
  text?: 'continue_with' | 'signup_with' | 'signin_with'
  /** Dónde va la línea «o» que lo separa del formulario. */
  divider?: 'above' | 'below'
}) {
  const [clientId, setClientId] = useState<string | null>(null)
  const [failed, setFailed] = useState(false)
  const box = useRef<HTMLDivElement>(null)
  const callback = useRef(onCredential)

  useEffect(() => { callback.current = onCredential })
  useEffect(() => { googleClientId().then(setClientId) }, [])

  useEffect(() => {
    if (!clientId) return
    let cancelled = false
    loadScript().then(() => {
      const el = box.current
      if (cancelled || !el || !window.google) return
      window.google.accounts.id.initialize({ client_id: clientId, ux_mode: 'popup', callback: (r) => callback.current(r.credential) })
      window.google.accounts.id.renderButton(el, {
        theme: 'outline', size: 'large', shape: 'pill', text, locale: 'es', width: Math.min(el.offsetWidth || 320, 400),
      })
    }).catch(() => setFailed(true))
    return () => { cancelled = true }
  }, [clientId, text])

  if (!clientId) return null
  const line = (
    <div className="flex items-center gap-3 text-xs text-slate-400" aria-hidden="true">
      <span className="h-px flex-1 bg-slate-200" />o<span className="h-px flex-1 bg-slate-200" />
    </div>
  )
  return (
    <div className="space-y-4">
      {divider === 'above' && line}
      {failed
        ? <p className="text-center text-xs text-slate-500">No se pudo cargar el botón de Google. Revisá tu conexión.</p>
        : <div ref={box} className="flex min-h-11 justify-center" />}
      {divider === 'below' && line}
    </div>
  )
}
