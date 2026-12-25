import { useEffect, useRef, useState } from 'react'
import { Button, Modal } from './ui'

interface Question {
  title: string
  text?: string
  /** Lo que dice el botón: la acción («Dar de baja»), no «Aceptar». */
  action: string
}

let show: ((q: Question, answer: (ok: boolean) => void) => void) | null = null

/** Pide confirmación con el diálogo de la app (reemplaza al cartel del navegador). Responde true si se acepta. */
export function confirmAction(q: Question): Promise<boolean> {
  return new Promise((resolve) => (show ? show(q, resolve) : resolve(false)))
}

/** Va una sola vez, en la raíz de la app. */
export function ConfirmHost() {
  const [open, setOpen] = useState<{ q: Question; answer: (ok: boolean) => void } | null>(null)
  const before = useRef<Element | null>(null)
  useEffect(() => {
    show = (q, answer) => {
      before.current = document.activeElement
      setOpen((prev) => { prev?.answer(false); return { q, answer } })
    }
    return () => { show = null }
  }, [])
  if (!open) return null
  const close = (ok: boolean) => {
    open.answer(ok)
    setOpen(null)
    if (before.current instanceof HTMLElement) before.current.focus()
  }
  return (
    <Modal title={open.q.title} onClose={() => close(false)}>
      {open.q.text && <p className="text-sm text-slate-700">{open.q.text}</p>}
      <div className="mt-5 flex flex-wrap justify-end gap-2">
        <button type="button" onClick={() => close(false)}
                className="rounded-lg border border-slate-300 bg-surface px-4 py-2 text-sm font-medium hover:bg-slate-50 max-sm:min-h-11">Volver</button>
        <Button type="button" autoFocus onClick={() => close(true)}>{open.q.action}</Button>
      </div>
    </Modal>
  )
}
