import { useEffect } from 'react'

const APP = 'Shift Manager'

/** Nombre de la pantalla en la pestaña del navegador (para distinguirlas y encontrarlas en el historial). */
export function usePageTitle(title: string | null | undefined) {
  useEffect(() => { if (title) document.title = `${title} · ${APP}` }, [title])
}
