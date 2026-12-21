import type { ReactNode } from 'react'
import { Link } from 'react-router-dom'
import { Card } from '../ui'
import { Icon } from './icons'

/** Tarjeta de sección del inicio: título, bajada opcional y un enlace a la página completa. */
export function Panel({ title, subtitle, link, linkLabel, children, className = '' }: {
  title: string; subtitle?: ReactNode; link?: string; linkLabel?: string; children: ReactNode; className?: string
}) {
  return (
    <Card className={`!p-0 ${className}`}>
      <div className="flex items-start justify-between gap-3 border-b border-slate-200 px-4 py-3.5 sm:px-5 sm:py-4">
        <div className="min-w-0">
          <h2 className="font-semibold text-slate-900">{title}</h2>
          {subtitle && <p className="mt-0.5 text-sm text-slate-500">{subtitle}</p>}
        </div>
        {link && linkLabel && (
          <Link to={link} className="inline-flex shrink-0 items-center gap-0.5 text-sm font-medium text-indigo-600 hover:underline">
            {linkLabel}<Icon name="chevronRight" className="h-4 w-4" />
          </Link>
        )}
      </div>
      <div className="px-4 py-4 sm:px-5">{children}</div>
    </Card>
  )
}

export type Tone = 'good' | 'warn' | 'bad' | 'neutral'

const TONE: Record<Tone, string> = {
  good: 'bg-emerald-50 text-emerald-700 ring-emerald-200',
  warn: 'bg-amber-50 text-amber-800 ring-amber-200',
  bad: 'bg-red-50 text-red-700 ring-red-200',
  neutral: 'bg-slate-100 text-slate-600 ring-slate-200',
}
const DOT: Record<Tone, string> = { good: 'bg-emerald-500', warn: 'bg-amber-500', bad: 'bg-red-500', neutral: 'bg-slate-400' }

/** Estado corto con punto de color: siempre lleva texto, el color solo acompaña. */
export function StatusPill({ tone, children }: { tone: Tone; children: ReactNode }) {
  return (
    <span className={`inline-flex items-center gap-1.5 rounded-full px-2 py-0.5 text-xs font-medium ring-1 ring-inset ${TONE[tone]}`}>
      <span aria-hidden className={`h-1.5 w-1.5 rounded-full ${DOT[tone]}`} />{children}
    </span>
  )
}

/** Barra de progreso: tramos de colores sobre un fondo gris (los porcentajes suman como mucho 100). */
export function ProgressBar({ parts, label }: { parts: { pct: number; cls: string }[]; label: string }) {
  return (
    <div role="img" aria-label={label} className="flex h-2 w-full gap-0.5 overflow-hidden rounded-full bg-slate-200">
      {parts.filter((p) => p.pct > 0).map((p, i) => (
        <div key={i} className={`h-full first:rounded-l-full last:rounded-r-full ${p.cls}`} style={{ width: `${Math.min(100, p.pct)}%` }} />
      ))}
    </div>
  )
}

/** Bloque gris de carga. */
export function Skeleton({ className = '' }: { className?: string }) {
  return <div aria-hidden className={`animate-pulse rounded-lg bg-slate-200/70 ${className}`} />
}
