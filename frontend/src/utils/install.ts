import { useSyncExternalStore } from 'react'

/** Instalar la app en el celular o la PC: el navegador avisa cuándo se puede (Chrome, Edge); en iPhone se hace a mano. */
interface InstallEvent extends Event { prompt: () => Promise<unknown> }

let pending: InstallEvent | null = null
const listeners = new Set<() => void>()
const set = (e: InstallEvent | null) => { pending = e; listeners.forEach((l) => l()) }

/** Se llama al arrancar: el aviso del navegador llega antes de que se dibuje el menú. */
export function watchInstall() {
  window.addEventListener('beforeinstallprompt', (e) => { e.preventDefault(); set(e as InstallEvent) })
  window.addEventListener('appinstalled', () => set(null))
}

const standalone = () => window.matchMedia('(display-mode: standalone)').matches || (navigator as { standalone?: boolean }).standalone === true
const isIos = () => /iphone|ipad|ipod/i.test(navigator.userAgent)

/** 'prompt' = se instala con un toque; 'ios' = hay que explicar cómo; null = ya instalada o el navegador no puede. */
export function useInstall(): { how: 'prompt' | 'ios' | null; install: () => void } {
  const event = useSyncExternalStore((l) => { listeners.add(l); return () => { listeners.delete(l) } }, () => pending)
  return {
    how: standalone() ? null : event ? 'prompt' : isIos() ? 'ios' : null,
    // cada aviso del navegador sirve una sola vez
    install: () => { event?.prompt().catch(() => {}); set(null) },
  }
}
