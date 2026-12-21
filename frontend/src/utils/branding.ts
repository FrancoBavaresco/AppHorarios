import { useSyncExternalStore } from 'react'
import { api, tokenStore } from '../services/api'

/** Apariencia de la empresa (la define el dueño en «Empresa»). Un color nulo usa el de la app. */
export interface Branding {
  brandColor: string | null
  brandColorDark: string | null
  headerColor: string | null
  headerColorDark: string | null
  backgroundColor: string | null
  backgroundColorDark: string | null
  hasLogo: boolean
  logoVersion: number
}

export type BrandingColors = Pick<Branding, 'brandColor' | 'brandColorDark' | 'headerColor' | 'headerColorDark' | 'backgroundColor' | 'backgroundColorDark'>

/** Colores de la app sin personalizar (index.css). */
export const DEFAULTS = {
  light: { brand: '#dc2626', header: '#dc2626', page: '#f9fafb', surface: '#ffffff', text: '#171717' },
  dark: { brand: '#dc2626', header: '#dc2626', page: '#121213', surface: '#1c1c1e', text: '#f3f4f6' },
}

/** Colores efectivos de un modo: el oscuro sin definir toma el claro; el encabezado sin definir, el principal. */
export function resolve(b: BrandingColors, mode: 'light' | 'dark') {
  const d = DEFAULTS[mode]
  const brand = (mode === 'dark' ? b.brandColorDark ?? b.brandColor : b.brandColor) ?? d.brand
  const header = (mode === 'dark' ? b.headerColorDark ?? b.headerColor : b.headerColor)
    ?? (b.brandColor || b.brandColorDark ? brand : d.header)
  const page = (mode === 'dark' ? b.backgroundColorDark : b.backgroundColor) ?? d.page
  return { brand, header, headerText: readableOn(header), page, surface: d.surface, text: d.text }
}

function luminance(hex: string) {
  const c = [1, 3, 5].map((i) => parseInt(hex.slice(i, i + 2), 16) / 255)
    .map((v) => (v <= 0.03928 ? v / 12.92 : ((v + 0.055) / 1.055) ** 2.4))
  return 0.2126 * c[0] + 0.7152 * c[1] + 0.0722 * c[2]
}

/** Contraste WCAG entre dos colores (1 a 21). */
export function contrast(a: string, b: string) {
  const [x, y] = [luminance(a), luminance(b)].sort((m, n) => n - m)
  return (x + 0.05) / (y + 0.05)
}

/** Texto blanco o casi negro, el que mejor se lea sobre ese fondo. */
export const readableOn = (bg: string) => (contrast(bg, '#ffffff') >= contrast(bg, '#171717') ? '#ffffff' : '#171717')

const mix = (c: string, pct: number, base: string) => `color-mix(in oklab, ${c} ${pct}%, ${base})`

/** Escala de la marca (las clases indigo-* son el color de marca) más los tonos que dependen de ella. */
function brandVars(c: string, mode: 'light' | 'dark') {
  if (mode === 'light') {
    return {
      '--color-indigo-50': mix(c, 8, 'white'), '--color-indigo-100': mix(c, 16, 'white'), '--color-indigo-200': mix(c, 30, 'white'),
      '--color-indigo-300': mix(c, 45, 'white'), '--color-indigo-400': mix(c, 70, 'white'), '--color-indigo-500': mix(c, 85, 'black'),
      '--color-indigo-600': c, '--color-indigo-700': mix(c, 75, 'black'), '--color-indigo-800': mix(c, 60, 'black'),
      '--color-indigo-900': mix(c, 45, 'black'),
      '--color-day-work': mix(c, 16, 'white'), '--color-day-today': mix(c, 30, 'white'),
      '--color-weekhead': mix(c, 85, 'black'), '--color-weekhead-weekend': mix(c, 70, 'black'), '--color-weekhead-text': readableOn(c),
    }
  }
  const s = '#161618'
  return {
    '--color-indigo-50': mix(c, 16, s), '--color-indigo-100': mix(c, 24, s), '--color-indigo-200': mix(c, 35, s),
    '--color-indigo-300': mix(c, 50, s), '--color-indigo-400': mix(c, 80, 'black'), '--color-indigo-500': mix(c, 85, 'white'),
    '--color-indigo-600': c, '--color-indigo-700': mix(c, 65, 'white'), '--color-indigo-800': mix(c, 45, 'white'),
    '--color-indigo-900': mix(c, 30, 'white'),
    '--color-day-work': mix(c, 14, '#1c1c1e'), '--color-day-today': mix(c, 24, '#1c1c1e'),
    '--color-weekhead': mix(c, 35, '#1c1c1e'), '--color-weekhead-weekend': mix(c, 26, '#121213'), '--color-weekhead-text': mix(c, 30, 'white'),
  }
}

/** Reglas CSS de la apariencia: van después de index.css y pisan sus variables (claro en :root, oscuro en html.dark). */
export function brandingCss(b: BrandingColors): string {
  const block = (mode: 'light' | 'dark') => {
    const r = resolve(b, mode)
    const vars: Record<string, string> = { '--color-header': r.header, '--color-header-text': r.headerText }
    const own = mode === 'dark' ? b.brandColorDark ?? b.brandColor : b.brandColor
    if (own) Object.assign(vars, brandVars(own, mode))
    if (mode === 'dark' ? b.backgroundColorDark : b.backgroundColor) vars['--color-page'] = r.page
    return Object.entries(vars).map(([k, v]) => `${k}: ${v};`).join(' ')
  }
  return `:root { ${block('light')} } html.dark { ${block('dark')} }`
}

const STYLE_ID = 'company-branding'
const DEFAULT_ICON = '/favicon.svg'

/** Aplica los colores a toda la app (o los quita con null). */
export function applyColors(b: BrandingColors | null) {
  let el = document.getElementById(STYLE_ID) as HTMLStyleElement | null
  if (!b) { el?.remove(); return }
  if (!el) {
    el = document.createElement('style')
    el.id = STYLE_ID
    document.head.appendChild(el)
  }
  el.textContent = brandingCss(b)
}

function setFavicon(url: string | null) {
  const link = document.querySelector<HTMLLinkElement>('link[rel="icon"]')
  if (!link) return
  link.type = url ? '' : 'image/svg+xml'
  link.href = url ?? DEFAULT_ICON
}

// Estado compartido: apariencia guardada de la empresa activa y la URL local del logo.
type State = { branding: Branding | null; logoUrl: string | null }
let state: State = { branding: null, logoUrl: null }
const listeners = new Set<() => void>()
const emit = () => listeners.forEach((l) => l())

function setState(next: State) {
  if (state.logoUrl && state.logoUrl !== next.logoUrl) URL.revokeObjectURL(state.logoUrl)
  state = next
  applyColors(next.branding)
  setFavicon(next.logoUrl)
  emit()
}

export function useBranding(): State {
  return useSyncExternalStore((l) => { listeners.add(l); return () => listeners.delete(l) }, () => state)
}

async function fetchLogo(): Promise<string | null> {
  const token = tokenStore.get()
  const res = await fetch('/api/company/branding/logo', { headers: token ? { Authorization: `Bearer ${token}` } : {} })
  return res.ok ? URL.createObjectURL(await res.blob()) : null
}

/** Carga la apariencia de la empresa activa (al entrar o cambiar de empresa). Si falla, queda la de la app. */
export async function loadBranding() {
  try {
    const b = await api<Branding>('/company/branding')
    setState({ branding: b, logoUrl: b.hasLogo ? await fetchLogo() : null })
  } catch {
    setState({ branding: null, logoUrl: null })
  }
}

/** Tras guardar en «Empresa»: deja como vigente la apariencia nueva (y vuelve a bajar el logo si cambió). */
export async function brandingSaved(b: Branding) {
  const logoChanged = b.logoVersion !== state.branding?.logoVersion
  const logoUrl = !b.hasLogo ? null : logoChanged ? await fetchLogo() : state.logoUrl
  setState({ branding: b, logoUrl })
}

/** Vuelve a pintar la apariencia guardada (al salir de la vista previa sin guardar). */
export const restoreBranding = () => applyColors(state.branding)

/** Al cerrar sesión: colores y favicon de la app. */
export const clearBranding = () => setState({ branding: null, logoUrl: null })
