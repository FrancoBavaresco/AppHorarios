import { useEffect } from 'react'
import { clearBranding, loadBranding, useBranding } from '../utils/branding'
import { NavLink, Outlet } from 'react-router-dom'
import NotificationBell from '../components/NotificationBell'
import ThemeToggle from '../components/ThemeToggle'
import { manages } from '../types/auth'
import { useAuth } from '../hooks/useAuth'

const linkCls = ({ isActive }: { isActive: boolean }) =>
  `rounded-md px-3 py-2 text-[15px] font-semibold ${isActive ? 'bg-indigo-50 text-indigo-700' : 'text-slate-900 hover:bg-slate-100'}`

/** Menú del encargado: primero lo de planificación y personal, después el resto. */
const MANAGER_MENU: [string, string][] = [
  ['/', 'Inicio'], ['/branches', 'Sucursales'], ['/templates', 'Horarios'], ['/alerts', 'Alertas'], ['/employees', 'Empleados'], ['/swaps', 'Intercambios'], ['/vacations', 'Vacaciones'],
  ['/team', 'Compañeros'], ['/hours', 'Horas'], ['/statistics', 'Estadísticas'], ['/settings', 'Empresa'],
]
const EMPLOYEE_MENU: [string, string][] = [
  ['/', 'Inicio'], ['/my-schedule', 'Mi horario'], ['/team', 'Compañeros'], ['/swaps', 'Intercambios'], ['/vacations', 'Vacaciones'],
  ['/hours', 'Horas'], ['/statistics', 'Estadísticas'],
]

export default function AppLayout() {
  const { me, logout, switchCompany } = useAuth()
  const { logoUrl } = useBranding()
  const companyId = me?.companyId
  // Apariencia de la empresa activa (colores y logo); al salir, la de la app
  useEffect(() => {
    if (companyId == null) return
    loadBranding()
    return () => clearBranding()
  }, [companyId])
  if (!me) return null

  return (
    <div className="min-h-svh">
      <header>
        {/* Encabezado (marca o logo de la empresa, empresa, notificaciones) y menú debajo */}
        <div className="bg-header text-header-text">
          <div className="mx-auto flex max-w-6xl flex-wrap items-center gap-3 px-4 py-3">
            {logoUrl
              ? <img src={logoUrl} alt={me.companyName} className="h-9 max-w-44 object-contain" />
              : <span className="text-xl font-extrabold tracking-wide">Shift Manager</span>}
            {me.companies.length > 1 ? (
              <select
                aria-label="Empresa activa"
                value={me.companyId}
                onChange={(e) => switchCompany(Number(e.target.value))}
                className="rounded-md border border-header-text/40 bg-surface px-2 py-1 text-base font-semibold text-slate-900"
              >
                {me.companies.map((c) => <option key={c.companyId} value={c.companyId}>{c.name}</option>)}
              </select>
            ) : (
              <span className="text-lg font-semibold text-header-text/90">{me.companyName}</span>
            )}
            <div className="ml-auto flex items-center gap-3 text-base">
              <ThemeToggle />
              <NotificationBell onDark />
              <span className="hidden font-semibold text-header-text sm:inline">{me.firstName} {me.lastName}</span>
              <button onClick={logout} className="rounded-md px-2 py-1 font-semibold text-header-text/90 hover:bg-header-text/15 hover:text-header-text">Salir</button>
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
