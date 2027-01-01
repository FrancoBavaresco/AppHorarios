import { useEffect, useRef, useState } from 'react'
import { Icon } from './dashboard/icons'
import type { StaffType } from '../types/employee'
import type React from 'react'
import type { ButtonHTMLAttributes, InputHTMLAttributes, ReactNode } from 'react'

export function Field({ label, error, ...props }: InputHTMLAttributes<HTMLInputElement> & { label: string; error?: string }) {
  const id = props.id ?? props.name
  // Las contraseñas se pueden mostrar para revisar lo escrito
  const secret = props.type === 'password'
  const [visible, setVisible] = useState(false)
  return (
    <div className="space-y-1">
      <label htmlFor={id} className="block text-sm font-medium text-slate-700">{label}</label>
      <div className="relative">
        <input
          id={id}
          {...props}
          type={secret && visible ? 'text' : props.type}
          aria-invalid={!!error}
          className={`block w-full rounded-lg border border-slate-300 bg-surface px-3 py-2 text-sm shadow-sm outline-none focus:border-indigo-500 focus:ring-2 focus:ring-indigo-200 aria-[invalid=true]:border-red-400 ${secret ? 'pr-20' : ''}`}
        />
        {secret && (
          <button type="button" onClick={() => setVisible(!visible)} aria-pressed={visible} aria-label={`Mostrar ${label.toLowerCase()}`}
                  className="absolute inset-y-0 right-0 rounded-r-lg px-3 text-xs font-medium text-slate-600 hover:text-slate-900">
            {visible ? 'Ocultar' : 'Mostrar'}
          </button>
        )}
      </div>
      {error && <p className="text-xs text-red-600">{error}</p>}
    </div>
  )
}

export function Button({ children, className = '', ...props }: ButtonHTMLAttributes<HTMLButtonElement>) {
  return (
    <button
      {...props}
      className={`inline-flex items-center justify-center rounded-lg bg-indigo-600 px-4 py-2 max-sm:min-h-11 text-sm font-semibold text-white shadow-sm hover:bg-indigo-500 disabled:cursor-not-allowed disabled:opacity-60 ${className}`}
    >
      {children}
    </button>
  )
}

export function Alert({ children }: { children: ReactNode }) {
  return (
    <div role="alert" className="flex items-start gap-2 rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-700">
      <Icon name="alert" className="mt-0.5 h-4 w-4" /><div className="min-w-0 flex-1">{children}</div>
    </div>
  )
}

/** Cartelito informativo (no es un error): explica por qué algo está vacío y, si sirve, ofrece adónde ir. */
export function InfoNote({ children, action, onAction }: { children: ReactNode; action?: string; onAction?: () => void }) {
  return (
    <div role="status" className="flex flex-wrap items-center gap-x-4 gap-y-2 rounded-lg border border-sky-200 bg-sky-50 px-3 py-2 text-sm text-sky-800">
      <span aria-hidden className="flex h-5 w-5 shrink-0 items-center justify-center rounded-full bg-sky-600 text-xs font-bold text-white">i</span>
      <p className="min-w-0 flex-1 basis-48">{children}</p>
      {action && onAction && (
        <button type="button" onClick={onAction} className="shrink-0 font-semibold text-sky-700 underline-offset-2 hover:underline">{action} →</button>
      )}
    </div>
  )
}

export function Card({ children, className = '' }: { children: ReactNode; className?: string }) {
  return <div className={`rounded-xl border border-slate-200 bg-surface p-6 shadow-sm ${className}`}>{children}</div>
}

/** Pestañas de una página: una sección a la vez. */
export function Tabs<K extends string>({ tabs, value, onChange, label }: { tabs: readonly (readonly [K, string])[]; value: K; onChange: (k: K) => void; label: string }) {
  return (
    <div role="tablist" aria-label={label} className="flex gap-1 overflow-x-auto border-b border-slate-200 text-sm">
      {tabs.map(([k, text]) => (
        <button key={k} type="button" role="tab" aria-selected={value === k} onClick={() => onChange(k)}
                className={`whitespace-nowrap px-4 py-2.5 font-medium max-sm:min-h-11 ${value === k ? 'border-b-2 border-indigo-600 text-indigo-700' : 'text-slate-600 hover:text-slate-900'}`}>
          {text}
        </button>
      ))}
    </div>
  )
}

/** Diálogo modal accesible (cierra con Escape o clic fuera). */
export function Modal({ title, onClose, children, wide = false }: {
  title: string; onClose: () => void; children: ReactNode; wide?: boolean
}) {
  const box = useRef<HTMLDivElement>(null)
  const close = useRef(onClose)
  useEffect(() => { close.current = onClose })
  const [opener] = useState(() => document.activeElement) // antes de que un autoFocus de adentro lo cambie

  // Con teclado: el foco entra al abrir, no sale con Tab, y vuelve adonde estaba al cerrar. Escape cierra el de más arriba
  useEffect(() => {
    const el = box.current!
    if (!el.contains(document.activeElement)) el.focus()
    const onKey = (e: KeyboardEvent) => {
      const all = document.querySelectorAll('[role="dialog"]')
      if (all[all.length - 1] !== el) return
      if (e.key === 'Escape') return close.current()
      if (e.key !== 'Tab') return
      const items = [...el.querySelectorAll<HTMLElement>('a[href], button, input, select, textarea, summary, [tabindex="0"]')]
        .filter((x) => !x.matches(':disabled') && x.getClientRects().length > 0)
      const edge = e.shiftKey ? items[0] : items[items.length - 1]
      const active = document.activeElement
      if (!active || active === edge || !el.contains(active) || (e.shiftKey && active === el)) {
        e.preventDefault()
        ;(e.shiftKey ? items[items.length - 1] : items[0])?.focus()
      }
    }
    document.addEventListener('keydown', onKey)
    return () => {
      document.removeEventListener('keydown', onKey)
      if (opener instanceof HTMLElement && opener.isConnected) opener.focus({ preventScroll: true })
    }
  }, [opener])

  return (
    <div className="fixed inset-0 z-50 flex items-end justify-center bg-slate-900/40 p-0 sm:items-center sm:p-4"
         onMouseDown={(e) => { if (e.target === e.currentTarget) onClose() }}>
      <div ref={box} tabIndex={-1} role="dialog" aria-modal="true" aria-label={title}
           className={`outline-none max-h-[92svh] w-full overflow-y-auto rounded-t-2xl bg-surface p-5 shadow-xl sm:rounded-2xl ${wide ? 'sm:max-w-2xl' : 'sm:max-w-md'}`}>
        <div className="mb-4 flex items-center justify-between gap-3">
          <h2 className="text-lg font-semibold">{title}</h2>
          <button type="button" onClick={onClose} aria-label="Cerrar" className="rounded-md px-2 text-xl max-sm:-my-2 max-sm:-mr-2 max-sm:min-h-11 max-sm:min-w-11 leading-none text-slate-400 hover:text-slate-700">×</button>
        </div>
        {children}
      </div>
    </div>
  )
}

export function SelectField({ label, error, children, ...props }:
  React.SelectHTMLAttributes<HTMLSelectElement> & { label: string; error?: string }) {
  const id = props.id ?? props.name
  return (
    <div className="space-y-1">
      <label htmlFor={id} className="block text-sm font-medium text-slate-700">{label}</label>
      <select id={id} {...props}
              className="block w-full rounded-lg border border-slate-300 bg-surface px-3 py-2 text-sm disabled:bg-slate-100">
        {children}
      </select>
      {error && <p className="text-xs text-red-600">{error}</p>}
    </div>
  )
}

export function Notice({ ok, children }: { ok: boolean; children: ReactNode }) {
  return ok
    ? <div role="status" className="rounded-lg border border-green-200 bg-green-50 px-3 py-2 text-sm text-green-700">{children}</div>
    : <Alert>{children}</Alert>
}

/** Tipos de empleado que rotan entre sucursales (el común no lleva etiqueta). */
export const STAFF_LABEL: Record<StaffType, string | null> = {
  REGULAR: null, FLOATER: 'Franquero', REINFORCEMENT: 'Refuerzo', TRIAL: 'Vendedor a prueba',
}
const STAFF_STYLE: Record<StaffType, string> = {
  REGULAR: '',
  FLOATER: 'bg-violet-50 text-violet-700 ring-violet-200',
  REINFORCEMENT: 'bg-emerald-50 text-emerald-700 ring-emerald-200',
  TRIAL: 'bg-orange-50 text-orange-700 ring-orange-200',
}

export function StaffTag({ type, small = false }: { type: StaffType | null | undefined; small?: boolean }) {
  if (!type || type === 'REGULAR') return null
  return (
    <span className={`whitespace-nowrap rounded font-medium ring-1 ${STAFF_STYLE[type]} ${small ? 'px-1 text-[10px]' : 'px-1.5 py-0.5 text-xs'}`}>
      {STAFF_LABEL[type]}
    </span>
  )
}
