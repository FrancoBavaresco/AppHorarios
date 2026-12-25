import { Fragment, useEffect, useState } from 'react'
import { clearBranding, loadBranding, useBranding } from '../utils/branding'
import { NavLink, Outlet, useLocation, useNavigate } from 'react-router-dom'
import { Icon } from '../components/dashboard/icons'
import NotificationBell from '../components/NotificationBell'
import ThemeToggle from '../components/ThemeToggle'
import { manages } from '../types/auth'
import { useAuth } from '../hooks/useAuth'

const linkCls = (isActive: boolean) =>
  `rounded-md px-2.5 py-2 text-[15px] font-semibold lg:px-2 ${isActive ? 'bg-indigo-50 text-indigo-700' : 'text-slate-900 hover:bg-slate-100'}`

interface MenuGroup { title: string; items: [string, string][] }

/** Menú por grupos: en pantallas grandes, una fila con separadores; en chicas, un panel desplegable con títulos. */
const MANAGER_MENU: MenuGroup[] = [
  { title: 'General', items: [['/', 'Inicio']] },
  { title: 'Planificación', items: [['/branches', 'Sucursales'], ['/templates', 'Horarios'], ['/alerts', 'Alertas']] },
  { title: 'Personal', items: [['/employees', 'Empleados'], ['/team', 'Compañeros']] },
  { title: 'Solicitudes', items: [['/vacations', 'Vacaciones'], ['/swaps', 'Intercambios']] },
  { title: 'Control', items: [['/hours', 'Horas'], ['/statistics', 'Estadísticas']] },
  { title: 'Configuración', items: [['/settings', 'Empresa']] },
]
const EMPLOYEE_MENU: MenuGroup[] = [
  { title: 'General', items: [['/', 'Inicio'], ['/my-schedule', 'Mi horario']] },
  { title: 'Personal', items: [['/team', 'Compañeros']] },
  { title: 'Solicitudes', items: [['/vacations', 'Vacaciones'], ['/swaps', 'Intercambios']] },
  { title: 'Control', items: [['/hours', 'Horas'], ['/statistics', 'Estadísticas']] },
]

/** Sección del menú a la que pertenece una ruta: los calendarios se abren desde su sucursal. */
const sectionOf = (path: string) => (path.startsWith('/schedules') ? '/branches' : path)

/** Sección actual para el botón del menú en pantallas chicas (la ruta más larga que coincide). */
function currentLabel(groups: MenuGroup[], path: string) {
  const all = groups.flatMap((g) => g.items)
  const hit = all.filter(([to]) => to === '/' ? path === '/' : path === to || path.startsWith(to + '/'))
    .sort((a, b) => b[0].length - a[0].length)[0]
  return hit?.[1] ?? 'Menú'
}

export default function AppLayout() {
  const { me, logout, switchCompany } = useAuth()
  const { logoUrl } = useBranding()
  const companyId = me?.companyId
  const { pathname } = useLocation()
  const navigate = useNavigate()
  const [menuOpen, setMenuOpen] = useState(false)
  // Apariencia de la empresa activa (colores y logo); al salir, la de la app
  useEffect(() => {
    if (companyId == null) return
    loadBranding()
    return () => clearBranding()
  }, [companyId])
  if (!me) return null

  async function changeCompany(id: number) {
    try {
      await switchCompany(id)
    } catch {
      return // sigue en la empresa actual
    }
    // Una ficha o un calendario (/employees/5) son de la otra empresa
    if (/\/\d+/.test(pathname)) navigate('/')
  }
  const menu = manages(me.role) ? MANAGER_MENU : EMPLOYEE_MENU
  const section = sectionOf(pathname)
  const cls = (to: string) => ({ isActive }: { isActive: boolean }) => linkCls(isActive || to === section)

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
                onChange={(e) => changeCompany(Number(e.target.value))}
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
          <nav aria-label="Principal" className="mx-auto max-w-6xl px-4 py-2">
            <div className="hidden flex-wrap items-center gap-y-1 lg:flex">
              {menu.map((g, i) => (
                <div key={g.title} role="group" aria-label={g.title} className="flex items-center gap-0.5">
                  {i > 0 && <span aria-hidden className="mx-1 h-5 w-px bg-slate-300" />}
                  {g.items.map(([to, label]) => <NavLink key={to} to={to} end={to === '/'} className={cls(to)}>{label}</NavLink>)}
                </div>
              ))}
            </div>
            <div className="lg:hidden">
              <button type="button" onClick={() => setMenuOpen((v) => !v)} aria-expanded={menuOpen} aria-controls="mobile-menu"
                      className="flex w-full items-center gap-2 rounded-md px-2 py-2 text-[15px] font-semibold text-slate-900 hover:bg-slate-100">
                <Icon name={menuOpen ? 'close' : 'menu'} className="h-5 w-5 text-slate-600" />
                <span className="text-slate-500">Menú</span>
                <span aria-hidden className="text-slate-300">/</span>
                <span className="truncate text-indigo-700">{currentLabel(menu, section)}</span>
              </button>
              {menuOpen && (
                <div id="mobile-menu" className="grid gap-4 pt-2 pb-3 sm:grid-cols-2 md:grid-cols-3">
                  {menu.map((g) => (
                    <div key={g.title} role="group" aria-label={g.title}>
                      <p className="mb-1 px-2.5 text-xs font-semibold uppercase tracking-wide text-slate-500">{g.title}</p>
                      <div className="flex flex-col">
                        {g.items.map(([to, label]) => <NavLink key={to} to={to} end={to === '/'} onClick={() => setMenuOpen(false)} className={cls(to)}>{label}</NavLink>)}
                      </div>
                    </div>
                  ))}
                </div>
              )}
            </div>
          </nav>
        </div>
      </header>
      <main className="mx-auto max-w-6xl px-4 py-6">
        {/* Al cambiar de empresa se monta todo de nuevo: ninguna pantalla queda con datos de la anterior */}
        <Fragment key={me.companyId}><Outlet /></Fragment>
      </main>
    </div>
  )
}
