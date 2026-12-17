import { NavLink, Outlet } from 'react-router-dom'
import NotificationBell from '../components/NotificationBell'
import ThemeToggle from '../components/ThemeToggle'
import { useAuth } from '../hooks/useAuth'

const linkCls = ({ isActive }: { isActive: boolean }) =>
  `rounded-md px-3 py-2 text-sm font-medium ${isActive ? 'bg-indigo-50 text-indigo-700' : 'text-slate-900 hover:bg-slate-100'}`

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
            <NavLink to="/" end className={linkCls}>Inicio</NavLink>
            {me.role !== 'MANAGER' && <NavLink to="/my-schedule" className={linkCls}>Mi horario</NavLink>}
            <NavLink to="/team" className={linkCls}>Compañeros</NavLink>
            <NavLink to="/swaps" className={linkCls}>Intercambios</NavLink>
            <NavLink to="/hours" className={linkCls}>Horas</NavLink>
            <NavLink to="/statistics" className={linkCls}>Estadísticas</NavLink>
            {me.role === 'MANAGER' && <NavLink to="/branches" className={linkCls}>Sucursales</NavLink>}
            {me.role === 'MANAGER' && <NavLink to="/templates" className={linkCls}>Horarios</NavLink>}
            {me.role === 'MANAGER' && <NavLink to="/employees" className={linkCls}>Empleados</NavLink>}
            {me.role === 'MANAGER' && <NavLink to="/settings" className={linkCls}>Empresa</NavLink>}
          </nav>
        </div>
      </header>
      <main className="mx-auto max-w-6xl px-4 py-6">
        <Outlet />
      </main>
    </div>
  )
}
