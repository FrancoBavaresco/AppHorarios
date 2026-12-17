import type { ShiftType } from '../../types/schedule'
import { templateHours } from './gridEditing'
import { Modal } from '../ui'

interface Props {
  /** Texto de la selección («Ana · lu 14/12» o «3 × 5 celdas»); null = nada seleccionado. */
  selectionLabel: string | null
  single: boolean
  clipLabel: string | null
  templates: ShiftType[]
  multi: boolean
  pasteMode: boolean
  busy: boolean
  note: { ok: boolean; text: string } | null
  onEdit: () => void
  onCopy: () => void
  onPaste: () => void
  onDelete: () => void
  onTemplate: (t: ShiftType) => void
  onToggleMulti: () => void
  onTogglePasteMode: () => void
  onClearClip: () => void
  onHelp: () => void
}

const btn = 'rounded-lg border border-slate-300 bg-surface px-2.5 py-1.5 sm:px-3 text-sm font-medium hover:bg-slate-50 disabled:opacity-40'
const toggle = (on: boolean) => `rounded-lg border px-2.5 py-1.5 sm:px-3 text-sm font-medium ${on ? 'border-indigo-600 bg-indigo-600 text-white' : 'border-slate-300 bg-surface hover:bg-slate-50'}`

/**
 * Barra de edición de la grilla (PC y celular): editar, copiar, pegar, borrar y plantillas a un toque.
 * Queda fija abajo para tenerla a mano mientras se recorre el mes.
 */
export default function GridToolbar(p: Props) {
  const has = p.selectionLabel !== null
  return (
    <div className="sticky bottom-2 z-30 space-y-2 rounded-xl border border-slate-200 bg-surface/95 p-3 shadow-lg backdrop-blur">
      <div className="flex flex-wrap items-center gap-2 text-sm">
        <span className="w-full min-w-0 truncate text-slate-600 sm:w-auto sm:flex-1">
          {has ? <><span className="font-medium text-slate-900">{p.selectionLabel}</span>{p.pasteMode && ' · tocá las celdas para pegar'}</>
            : 'Tocá una celda para seleccionarla; tocala de nuevo (o doble clic) para editarla.'}
        </span>
        <button className={btn} disabled={!has || !p.single || p.busy} onClick={p.onEdit}>Editar</button>
        <button className={btn} disabled={!has || p.busy} onClick={p.onCopy} aria-keyshortcuts="Control+C">Copiar</button>
        <button className={btn} disabled={!has || !p.clipLabel || p.busy} onClick={p.onPaste} aria-keyshortcuts="Control+V">Pegar</button>
        <button className={`${btn} hover:text-red-700`} disabled={!has || p.busy} onClick={p.onDelete} aria-keyshortcuts="Delete">Borrar</button>
        <button className={toggle(p.multi)} onClick={p.onToggleMulti} aria-pressed={p.multi} aria-keyshortcuts="Shift+ArrowRight">
          <span className="sm:hidden">Varias</span><span className="hidden sm:inline">Seleccionar varias</span>
        </button>
        <button className="rounded-lg px-2 py-1.5 text-sm font-medium text-indigo-600 hover:underline" onClick={p.onHelp} aria-keyshortcuts="Shift+?">Atajos</button>
      </div>

      {p.clipLabel && (
        <div className="flex flex-wrap items-center gap-2 rounded-lg bg-indigo-50 px-3 py-1.5 text-sm">
          <span className="min-w-0 flex-1 truncate">Copiado: <span className="font-medium">{p.clipLabel}</span></span>
          <button className={toggle(p.pasteMode)} onClick={p.onTogglePasteMode} aria-pressed={p.pasteMode}>Pegar al tocar</button>
          <button className="text-xs text-slate-500 hover:text-slate-900" onClick={p.onClearClip}>Soltar (Esc)</button>
        </div>
      )}

      <div className="flex gap-1.5 overflow-x-auto pb-0.5" aria-label="Plantillas">
        {p.templates.map((t, i) => {
          const h = templateHours(t)
          return (
            <button key={t.id} disabled={!has || p.busy} onClick={() => p.onTemplate(t)}
                    title={`Asignar «${t.name}» a la selección${i < 9 ? ` (tecla ${i + 1})` : ''}`}
                    className="flex shrink-0 items-center gap-1.5 rounded-full border border-slate-300 bg-surface px-2.5 py-1 text-xs font-medium hover:bg-slate-50 disabled:opacity-40">
              {i < 9 && <kbd className="rounded bg-slate-100 px-1 font-mono text-[10px] text-slate-500">{i + 1}</kbd>}
              <span className="h-2.5 w-2.5 rounded-full" style={{ backgroundColor: t.color }} aria-hidden="true" />
              {t.name}{h !== null && <span className="text-slate-400">{h} h</span>}
            </button>
          )
        })}
      </div>

      {p.note && <p role="status" className={`text-sm ${p.note.ok ? 'text-green-700' : 'text-red-700'}`}>{p.note.text}</p>}
    </div>
  )
}

const SHORTCUTS: [string, string][] = [
  ['Flechas', 'Moverse entre celdas'],
  ['Mayús + flechas / Mayús + clic', 'Seleccionar varias celdas'],
  ['Enter o doble clic', 'Editar la celda (o crear un turno)'],
  ['Ctrl + C', 'Copiar la selección'],
  ['Ctrl + X', 'Cortar (copiar y quitar)'],
  ['Ctrl + V', 'Pegar: una celda copiada se repite en toda la selección'],
  ['1 … 9', 'Asignar la plantilla con ese número'],
  ['Supr o Retroceso', 'Quitar los turnos de la selección'],
  ['Esc', 'Soltar lo copiado / deseleccionar'],
  ['?', 'Ver esta ayuda'],
]

export function ShortcutsHelp({ onClose }: { onClose: () => void }) {
  return (
    <Modal title="Atajos de la grilla" onClose={onClose}>
      <div className="space-y-4 text-sm">
        <div>
          <h3 className="mb-2 font-semibold">En la PC</h3>
          <table className="w-full">
            <tbody className="divide-y divide-slate-100">
              {SHORTCUTS.map(([k, v]) => (
                <tr key={k}><td className="py-1.5 pr-3"><kbd className="whitespace-nowrap rounded border border-slate-300 bg-slate-50 px-1.5 py-0.5 font-mono text-xs">{k}</kbd></td><td className="py-1.5 text-slate-600">{v}</td></tr>
              ))}
            </tbody>
          </table>
          <p className="mt-1 text-xs text-slate-500">En Mac, Cmd en lugar de Ctrl. Lo copiado se puede pegar en otro mes o en otra sucursal.</p>
        </div>
        <div>
          <h3 className="mb-2 font-semibold">En el celular</h3>
          <ul className="list-disc space-y-1 pl-5 text-slate-600">
            <li>Tocá una celda para seleccionarla y tocala otra vez para editarla.</li>
            <li>Con «Seleccionar varias», cada toque extiende la selección desde la primera celda.</li>
            <li>«Copiar» y después «Pegar al tocar»: cada celda que toques recibe el turno copiado.</li>
            <li>Las plantillas de abajo asignan ese horario a todas las celdas seleccionadas.</li>
          </ul>
        </div>
      </div>
    </Modal>
  )
}
