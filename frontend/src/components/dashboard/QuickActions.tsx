import { Link } from 'react-router-dom'
import { Icon, type IconName } from './icons'

const ACTIONS: [string, IconName, string][] = [
  ['/schedules', 'calendarCheck', 'Crear horarios'],
  ['/employees/new', 'userPlus', 'Invitar empleados'],
  ['/vacations', 'sun', 'Gestionar vacaciones'],
  ['/swaps', 'swap', 'Revisar intercambios'],
  ['/statistics', 'chart', 'Ver estadísticas'],
]

/** Accesos rápidos a las páginas de siempre. */
export default function QuickActions() {
  return (
    <nav aria-label="Accesos rápidos">
      <h2 className="mb-2 text-xs font-semibold uppercase tracking-wide text-slate-500">Accesos rápidos</h2>
      <ul className="grid grid-cols-2 gap-2 sm:grid-cols-3 lg:grid-cols-5">
        {ACTIONS.map(([to, icon, label]) => (
          <li key={to}>
            <Link to={to} className="flex h-full items-center gap-2.5 rounded-lg border border-slate-200 bg-surface px-3 py-2.5 text-sm font-medium text-slate-800 shadow-sm hover:border-indigo-300 hover:text-indigo-700">
              <Icon name={icon} className="h-4.5 w-4.5 text-indigo-600" />{label}
            </Link>
          </li>
        ))}
      </ul>
    </nav>
  )
}
