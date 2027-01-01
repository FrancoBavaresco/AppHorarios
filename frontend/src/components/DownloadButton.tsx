import { useState } from 'react'

const base = 'rounded-lg border border-slate-300 bg-surface px-3 py-2 text-sm font-medium hover:bg-slate-50 max-sm:min-h-11 disabled:opacity-50'

/** Botón que descarga un archivo (Excel o PDF) y muestra «…» mientras tanto. */
export default function DownloadButton({ label, download, onError, className = base, ariaLabel }: {
  label: string
  download: () => Promise<void>
  onError?: () => void
  className?: string
  ariaLabel?: string
}) {
  const [busy, setBusy] = useState(false)
  return (
    <button type="button" disabled={busy} aria-label={ariaLabel} className={className}
            onClick={async () => {
              setBusy(true)
              try { await download() } catch { onError?.() } finally { setBusy(false) }
            }}>
      {busy ? 'Descargando…' : label}
    </button>
  )
}
