import { useState } from 'react'
import type { InvitationLink } from '../types/employee'
import { formatDateTime } from '../utils/format'

/** Muestra el enlace de invitación una sola vez: el servidor no lo puede volver a mostrar. */
export default function InviteLinkBox({ link }: { link: InvitationLink }) {
  const [copied, setCopied] = useState(false)

  async function copy() {
    await navigator.clipboard.writeText(link.inviteUrl)
    setCopied(true)
    setTimeout(() => setCopied(false), 2000)
  }

  return (
    <div className="space-y-2 rounded-lg border border-indigo-200 bg-indigo-50 p-3">
      <p className="text-sm text-indigo-900">
        {link.emailed
          ? <>Le enviamos la invitación por correo. Si no le llega, compartí este enlace para que la acepte. </>
          : <>
              {link.notEmailed === 'OWNER_UNVERIFIED' && <>No salió por correo porque el dueño todavía no confirmó el suyo. </>}
              {link.notEmailed === 'DAILY_LIMIT' && <>No salió por correo porque se llegó al tope de envíos de hoy. </>}
              Compartí este enlace con la persona para que acepte la invitación.{' '}
            </>}
        Vence el {formatDateTime(link.expiresAt)}. Guardalo ahora: no se vuelve a mostrar (podés generar uno nuevo).
      </p>
      <div className="flex gap-2">
        <input readOnly value={link.inviteUrl} onFocus={(e) => e.target.select()} aria-label="Enlace de invitación"
               className="min-w-0 flex-1 rounded-md border border-indigo-200 bg-surface px-2 py-1 font-mono text-xs" />
        <button type="button" onClick={copy}
                className="rounded-md bg-indigo-600 px-3 py-1 text-xs font-semibold text-white hover:bg-indigo-500">
          {copied ? 'Copiado' : 'Copiar'}
        </button>
      </div>
    </div>
  )
}
