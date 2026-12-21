import { NavLink, Outlet } from 'react-router-dom'
import NotificationBell from '../components/NotificationBell'
import ThemeToggle from '../components/ThemeToggle'
import { manages } from '../types/auth'
import { useAuth } from '../hooks/useAuth'

const linkCls = ({ isActive }: { isActive: boolean }) =>
  `rounded-md px-3 py-2 text-sm font-medium ${isActive ? 'bg-indigo-50 text-indigo-700' : 'text-slate-900 hover:bg-slate-100'}`

/** Menú del encargado: primero lo de planificación y personal, después el resto. */
const MANAGER_MENU: [string, string][] = [
  ['/', 'Inicio'], ['/branches', 'Sucursales'], ['/templates', 'Horarios'], ['/alerts', 'Alertas'], ['/employees', 'Empleados'], ['/swaps', 'Intercambios'],
  ['/team', 'Compañeros'], ['/hours', 'Horas'], ['/statistics', 'Estadísticas'], ['/settings', 'Empresa'],
]
const EMPLOYEE_MENU: [string, string][] = [
  ['/', 'Inicio'], ['/my-schedule', 'Mi horario'], ['/team', 'Compañeros'], ['/swaps', 'Intercambios'],
  ['/hours', 'Horas'], ['/statistics', 'Estadísticas'],
]

export default function AppLayout() {
  const { me, logout, switchCompany } = useAuth()
  if (!me) return null

  return (
    <div className="min-h-svh">
      <header>
        {/* Encabezado rojo (marca, empresa, notificaciones) y menú blanco debajo */}
        <div className="bg-indigo-600 text-white">
          <div className="mx-auto flex max-w-6xl flex-wrap items-center gap-3 px-4 py-3">
            <span className="font-bold tracking-wide">Shift Manager</span>
            {me.companies.length > 1 ? (
              <select
                aria-label="Empresa activa"
                value={me.companyId}
                onChange={(e) => switchCompany(Number(e.target.value))}
                className="rounded-md border border-white/40 bg-surface px-2 py-1 text-sm text-slate-900"
              >
                {me.companies.map((c) => <option key={c.companyId} value={c.companyId}>{c.name}</option>)}
              </select>
            ) : (
              <span className="text-sm text-white/80">{me.companyName}</span>
            )}
            <div className="ml-auto flex items-center gap-3 text-sm">
              <ThemeToggle />
              <NotificationBell onDark />
              <span className="hidden text-white/90 sm:inline">{me.firstName} {me.lastName}</span>
              <button onClick={logout} className="rounded-md px-2 py-1 text-white/90 hover:bg-white/15 hover:text-white">Salir</button>
            </div>
          </div>
        </div>
        <div className="border-b border-slate-300 bg-surface">
          <nav className="mx-auto flex max-w-6xl flex-wrap gap-1 px-4 py-2">
            {(manages(me.role) ? MANAGER_MENU : EMPLOYEE_MENU).map(([to, label]) => (
              <NavLink key={to} to={to} end={to === '/'} className={linkCls}>{label}</NavLink>
            ))}
          </nav>
        </div>
      </header>
      <main className="mx-auto max-w-6xl px-4 py-6">
        <Outlet />
      </main>
    </div>
  )
}
