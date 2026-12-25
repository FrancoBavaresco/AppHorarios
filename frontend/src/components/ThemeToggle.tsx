import { setTheme, useTheme } from '../utils/theme'

/** Botón para alternar entre modo claro y oscuro (pensado para el encabezado rojo). */
export default function ThemeToggle() {
  const theme = useTheme()
  const dark = theme === 'dark'
  return (
    <button type="button" onClick={() => setTheme(dark ? 'light' : 'dark')}
            aria-label={dark ? 'Pasar a modo claro' : 'Pasar a modo oscuro'} title={dark ? 'Modo claro' : 'Modo oscuro'}
            className="flex h-11 w-11 items-center justify-center rounded-md sm:h-8 sm:w-8 text-header-text/90 hover:bg-header-text/15 hover:text-header-text">
      {dark ? (
        <svg viewBox="0 0 24 24" className="h-5 w-5" fill="none" stroke="currentColor" strokeWidth="2" aria-hidden="true">
          <circle cx="12" cy="12" r="4" />
          <path d="M12 2v2M12 20v2M4.93 4.93l1.41 1.41M17.66 17.66l1.41 1.41M2 12h2M20 12h2M4.93 19.07l1.41-1.41M17.66 6.34l1.41-1.41" />
        </svg>
      ) : (
        <svg viewBox="0 0 24 24" className="h-5 w-5" fill="none" stroke="currentColor" strokeWidth="2" aria-hidden="true">
          <path d="M21 12.79A9 9 0 1 1 11.21 3 7 7 0 0 0 21 12.79z" />
        </svg>
      )}
    </button>
  )
}
