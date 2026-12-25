import { lazy, type ComponentType } from 'react'

const KEY = 'sm.reloaded'
const WAIT = 60_000

/**
 * Pantalla que se descarga al abrirla. Si la app estaba abierta desde antes de una actualización, su archivo ya no
 * existe: se recarga la página para tomar la versión nueva (una vez por minuto como máximo, para no quedar en un ciclo).
 * Sin conexión no se recarga: el error llega a ErrorBoundary, que lo explica.
 */
export function lazyPage(load: () => Promise<{ default: ComponentType }>) {
  return lazy(async () => {
    try {
      return await load()
    } catch (err) {
      if (Date.now() - Number(sessionStorage.getItem(KEY) ?? 0) < WAIT) throw err
      const site = await fetch('/', { cache: 'no-store' }).catch(() => null)
      if (!site?.ok) throw err
      sessionStorage.setItem(KEY, String(Date.now()))
      window.location.reload()
      return new Promise<never>(() => {}) // sigue «Cargando…» hasta que recarga
    }
  })
}
