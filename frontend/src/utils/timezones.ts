export const DEFAULT_TIME_ZONE = Intl.DateTimeFormat().resolvedOptions().timeZone || 'America/Argentina/Buenos_Aires'

export const TIME_ZONES: string[] =
  typeof Intl.supportedValuesOf === 'function' ? Intl.supportedValuesOf('timeZone') : [DEFAULT_TIME_ZONE, 'UTC']

/**
 * Zonas para un selector. La lista del navegador usa los nombres canónicos (p. ej. America/Buenos_Aires) y puede no
 * incluir el que tiene guardado la empresa (America/Argentina/Buenos_Aires): se agrega arriba para no mostrar otra.
 */
export function zoneOptions(current?: string | null): string[] {
  return current && !TIME_ZONES.includes(current) ? [current, ...TIME_ZONES] : TIME_ZONES
}
