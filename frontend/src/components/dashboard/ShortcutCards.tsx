import { Link } from 'react-router-dom'
import { Icon, type IconName } from './icons'

export interface Shortcut { to: string; icon: IconName; title: string; text: string; /** Cantidad que espera algo de quien mira. */ badge?: number }

/** Cards que llevan a otra pantalla: ícono, nombre y una línea que dice qué se hace ahí. */
export default function ShortcutCards({ title, items }: { title: string; items: Shortcut[] }) {
  return (
    <nav aria-label={title}>
      <h2 className="mb-3 font-semibold text-slate-900">{title}</h2>
      <ul className="grid grid-cols-2 gap-3 lg:grid-cols-3 lg:gap-4">
        {items.map((s) => (
          <li key={s.to}>
            <Link to={s.to} className="flex h-full flex-col gap-3 rounded-xl border border-slate-200 bg-surface p-4 shadow-sm hover:border-indigo-300 sm:flex-row sm:items-center">
              <span className="flex h-10 w-10 shrink-0 items-center justify-center rounded-lg bg-indigo-50 text-indigo-600"><Icon name={s.icon} /></span>
              <span className="min-w-0 flex-1">
                <span className="flex items-center gap-2 font-semibold text-slate-900">
                  {s.title}
                  {!!s.badge && <span className="min-w-6 rounded-full bg-indigo-600 px-1.5 text-center text-xs text-white">{s.badge}</span>}
                </span>
                <span className="mt-0.5 block text-sm text-slate-600">{s.text}</span>
              </span>
              <Icon name="chevronRight" className="h-5 w-5 text-slate-400 max-sm:hidden" />
            </Link>
          </li>
        ))}
      </ul>
    </nav>
  )
}
