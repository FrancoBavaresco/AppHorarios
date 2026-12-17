import { useEffect, useState } from 'react'

/** Modo claro / oscuro. Se guarda en el navegador; sin elección, sigue la preferencia del sistema. */
export type Theme = 'light' | 'dark'

const KEY = 'sm.theme'
const EVENT = 'sm-theme'

export function currentTheme(): Theme {
  const saved = localStorage.getItem(KEY)
  if (saved === 'light' || saved === 'dark') return saved
  return window.matchMedia?.('(prefers-color-scheme: dark)').matches ? 'dark' : 'light'
}

/** Aplica el tema a <html> (clase `dark`); se llama al arrancar, antes de pintar la app. */
export function applyTheme(theme: Theme = currentTheme()) {
  document.documentElement.classList.toggle('dark', theme === 'dark')
}

export function setTheme(theme: Theme) {
  localStorage.setItem(KEY, theme)
  applyTheme(theme)
  window.dispatchEvent(new Event(EVENT))
}

/** Tema activo; se actualiza al cambiarlo desde el botón o desde el sistema (si no hay elección guardada). */
export function useTheme(): Theme {
  const [theme, set] = useState<Theme>(currentTheme)
  useEffect(() => {
    const sync = () => { applyTheme(); set(currentTheme()) }
    const media = window.matchMedia?.('(prefers-color-scheme: dark)')
    window.addEventListener(EVENT, sync)
    media?.addEventListener('change', sync)
    return () => { window.removeEventListener(EVENT, sync); media?.removeEventListener('change', sync) }
  }, [])
  return theme
}
