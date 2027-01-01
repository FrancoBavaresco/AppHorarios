import { Fragment, useEffect, useState } from 'react'
import { clearBranding, loadBranding, useBranding } from '../utils/branding'
import { NavLink, Outlet, useLocation, useNavigate } from 'react-router-dom'
import { Icon } from '../components/dashboard/icons'
import ErrorBoundary from '../components/ErrorBoundary'
import NotificationBell from '../components/NotificationBell'
import ThemeToggle from '../components/ThemeToggle'
import VerifyEmailNote from '../components/VerifyEmailNote'
import { Modal } from '../components/ui'
import { manages } from '../types/auth'
import { useInstall } from '../utils/install'
import { useAuth } from '../hooks/useAuth'
import { usePageTitle } from '../hooks/usePageTitle'

const itemCls = (active: boolean) =>
  `rounded-md px-2.5 py-3 text-[15px] font-semibold whitespace-nowrap md:px-3 md:py-2 ${active ? 'bg-indigo-50 text-indigo-700' : 'text-slate-900 hover:bg-slate-100'}`
const linkCls = ({ isActive }: { isActive: boolean }) => itemCls(isActive)

/** Ruta, nombre y, para el desplegable, qué se hace ahí. */
type MenuItem = [to: string, label: string, hint?: string]
/** `direct`: sus páginas van sueltas en la barra; los demás grupos se abren al tocarlos. */
interface MenuGroup { title: string; direct?: boolean; items: MenuItem[] }

/** Menú por grupos: en pantallas grandes, pocas entradas con desplegable; en chicas, un panel con títulos. */
const MANAGER_MENU: MenuGroup[] = [
  { title: 'General', direct: true, items: [['/', 'Inicio'], ['/schedules', 'Horarios']] },
  { title: 'Personal', items: [['/employees', 'Empleados', 'Sumar, editar o dar de baja'], ['/team', 'Planilla del personal', 'Quién trabaja cada día']] },
  { title: 'Solicitudes', items: [['/vacations', 'Vacaciones', 'Pedidos, períodos y cupo'], ['/absences', 'Ausencias', 'Faltas y licencias'], ['/swaps', 'Intercambios', 'Cambios de turno entre compañeros']] },
  { title: 'Control', items: [['/alerts', 'Alertas', 'Lo que hay que revisar en los turnos'], ['/hours', 'Horas', 'Trabajadas y extras'], ['/statistics', 'Estadísticas', 'Totales del mes e informes']] },
  { title: 'Configuración', items: [['/branches', 'Sucursales', 'Locales, apertura y cierre'], ['/templates', 'Plantillas', 'Turnos tipo, festivos y días cerrados'], ['/settings', 'Empresa', 'Datos y apariencia']] },
]
const EMPLOYEE_MENU: MenuGroup[] = [
  { title: 'General', direct: true, items: [['/', 'Inicio'], ['/my-schedule', 'Mi horario'], ['/team', 'Compañeros']] },
  { title: 'Solicitudes', items: [['/vacations', 'Vacaciones', 'Pedí tus días'], ['/absences', 'Ausencias', 'Avisá que no podés ir'], ['/swaps', 'Intercambios', 'Cambiá un turno con un compañero']] },
  { title: 'Mis horas', items: [['/hours', 'Horas', 'Extras y registradas'], ['/statistics', 'Estadísticas', 'Tu resumen del mes']] },
]

const isAt = (to: string, path: string) => to === '/' ? path === '/' : path === to || path.startsWith(to + '/')

/** Grupo del menú en pantallas grandes: se abre al tocarlo y se cierra al elegir, al salir o con Escape. */
function MenuDropdown({ group, path }: { group: MenuGroup; path: string }) {
  const [open, setOpen] = useState(false)
  return (
    <div className="relative" onBlur={(e) => { if (!e.currentTarget.contains(e.relatedTarget)) setOpen(false) }}
         onKeyDown={(e) => { if (e.key === 'Escape') setOpen(false) }}>
      <button type="button" aria-expanded={open} onClick={() => setOpen((v) => !v)}
              className={`flex items-center gap-1 ${itemCls(group.items.some(([to]) => isAt(to, path)))}`}>
        {group.title}<Icon name="chevronRight" className={`h-4 w-4 transition-transform ${open ? '-rotate-90' : 'rotate-90'}`} />
      </button>
      {open && (
        <div className="absolute left-0 top-full z-40 mt-1 w-60 rounded-xl lg:w-72 border border-slate-200 bg-surface p-1.5 shadow-xl">
          {group.items.map(([to, label, hint]) => (
            <NavLink key={to} to={to} onClick={() => setOpen(false)}
                     className={({ isActive }) => `block rounded-lg px-3 py-2 ${isActive ? 'bg-indigo-50 text-indigo-700' : 'text-slate-900 hover:bg-slate-100'}`}>
              <span className="block text-[15px] font-semibold">{label}</span>
              {hint && <span className="block text-sm text-slate-600">{hint}</span>}
            </NavLink>
          ))}
        </div>
      )}
    </div>
  )
}

/** Sección actual para el botón del menú en pantallas chicas (la ruta más larga que coincide). */
function currentLabel(groups: MenuGroup[], path: string) {
  if (path === '/account') return 'Mi cuenta'
  const all = groups.flatMap((g) => g.items)
  const hit = all.filter(([to]) => isAt(to, path))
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
  const { how: installHow, install } = useInstall()
  const [iosHelp, setIosHelp] = useState(false)
  // Apariencia de la empresa activa (colores y logo); al salir, la de la app
  useEffect(() => {
    if (companyId == null) return
    loadBranding()
    return () => clearBranding()
  }, [companyId])
  // Un calendario, una ficha o una sucursal ponen después su propio nombre
  usePageTitle(me && currentLabel(manages(me.role) ? MANAGER_MENU : EMPLOYEE_MENU, pathname))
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

  return (
    <div className="min-h-svh">
      <header>
        {/* Encabezado (marca o logo de la empresa, empresa, notificaciones) y menú debajo */}
        <div className="bg-header text-header-text">
          <div className="mx-auto flex max-w-6xl items-center gap-2 px-4 py-1.5 sm:gap-3 sm:py-3">
            {logoUrl
              ? <img src={logoUrl} alt={me.companyName} className="h-9 max-w-28 object-contain sm:max-w-44" />
              // en el celular va solo el nombre de la empresa: la marca y los botones no entran en un renglón
              : <span className="hidden text-xl font-extrabold tracking-wide sm:inline">Shift Manager</span>}
            {me.companies.length > 1 ? (
              <select
                aria-label="Empresa activa"
                value={me.companyId}
                onChange={(e) => changeCompany(Number(e.target.value))}
                className="min-w-0 rounded-md border border-header-text/40 max-sm:min-h-11 bg-surface px-2 py-1 text-base font-semibold text-slate-900"
              >
                {me.companies.map((c) => <option key={c.companyId} value={c.companyId}>{c.name}</option>)}
              </select>
            ) : (
              <span className={`min-w-0 truncate text-lg font-semibold text-header-text/90 ${logoUrl ? 'max-sm:hidden' : ''}`}>{me.companyName}</span>
            )}
            <div className="ml-auto flex shrink-0 items-center text-base sm:gap-3">
              <ThemeToggle />
              <NotificationBell onDark />
              <NavLink to="/account" title="Mi cuenta" aria-label={`Mi cuenta (${me.firstName} ${me.lastName})`}
                       className="hidden items-center gap-1.5 rounded-md px-2 py-1 font-semibold text-header-text hover:bg-header-text/15 sm:inline-flex">
                <Icon name="user" className="h-4 w-4" />{me.firstName} {me.lastName}
              </NavLink>
              <button onClick={logout} className="rounded-md px-2 py-1 font-semibold text-header-text/90 max-sm:min-h-11 hover:bg-header-text/15 hover:text-header-text">Salir</button>
            </div>
          </div>
        </div>
        <div className="border-b border-slate-300 bg-surface">
          <nav aria-label="Principal" className="mx-auto max-w-6xl px-4 py-1 sm:py-2">
            <div className="hidden items-center gap-1 md:flex">
              {menu.map((g) => g.direct
                ? g.items.map(([to, label]) => <NavLink key={to} to={to} end={to === '/'} className={linkCls}>{label}</NavLink>)
                : <MenuDropdown key={g.title} group={g} path={pathname} />)}
            </div>
            <div className="md:hidden">
              <button type="button" onClick={() => setMenuOpen((v) => !v)} aria-expanded={menuOpen} aria-controls="mobile-menu"
                      className="flex min-h-11 w-full items-center gap-2 rounded-md px-2 text-[15px] font-semibold text-slate-900 hover:bg-slate-100">
                <Icon name={menuOpen ? 'close' : 'menu'} className="h-5 w-5 text-slate-600" />
                <span className="text-slate-500">Menú</span>
                <span aria-hidden className="text-slate-300">/</span>
                <span className="truncate text-indigo-700">{currentLabel(menu, pathname)}</span>
              </button>
              {menuOpen && (
                <div id="mobile-menu" className="grid grid-cols-2 gap-4 pt-2 pb-3">
                  {menu.map((g) => (
                    <div key={g.title} role="group" aria-label={g.title}>
                      <p className="mb-1 px-2.5 text-xs font-semibold uppercase tracking-wide text-slate-500">{g.title}</p>
                      <div className="flex flex-col">
                        {g.items.map(([to, label]) => <NavLink key={to} to={to} end={to === '/'} onClick={() => setMenuOpen(false)} className={linkCls}>{label}</NavLink>)}
                      </div>
                    </div>
                  ))}
                  <NavLink to="/account" onClick={() => setMenuOpen(false)}
                           className="col-span-full flex min-h-11 items-center gap-2 rounded-md border border-slate-300 px-3 text-[15px] font-semibold">
                    <Icon name="user" className="h-5 w-5 text-indigo-600" />Mi cuenta<span className="truncate font-normal text-slate-600">{me.firstName} {me.lastName}</span>
                  </NavLink>
                  {installHow && (
                    <button type="button" onClick={() => { setMenuOpen(false); if (installHow === 'ios') setIosHelp(true); else install() }}
                            className="flex min-h-11 items-center gap-2 rounded-md border border-slate-300 px-3 text-left text-[15px] font-semibold col-span-full">
                      <Icon name="plus" className="h-5 w-5 text-indigo-600" />Instalar la app en este dispositivo
                    </button>
                  )}
                </div>
              )}
            </div>
            {iosHelp && (
              <Modal title="Instalar en el iPhone" onClose={() => setIosHelp(false)}>
                <ol className="list-decimal space-y-2 pl-5 text-sm">
                  <li>Abrí esta página en Safari.</li>
                  <li>Tocá el botón «Compartir» (el cuadrado con la flecha hacia arriba).</li>
                  <li>Elegí «Agregar a inicio» y confirmá.</li>
                </ol>
              </Modal>
            )}
          </nav>
        </div>
      </header>
      <main className="mx-auto max-w-6xl px-4 py-4 sm:py-6">
        <VerifyEmailNote />
        {/* Al cambiar de empresa se monta todo de nuevo: ninguna pantalla queda con datos de la anterior */}
        <Fragment key={me.companyId}><ErrorBoundary key={pathname}><Outlet /></ErrorBoundary></Fragment>
      </main>
    </div>
  )
}
