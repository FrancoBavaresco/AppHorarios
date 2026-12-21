import { useEffect, useRef, useState, type ChangeEvent } from 'react'
import { useAuth } from '../../hooks/useAuth'
import { api, ApiError } from '../../services/api'
import {
  applyColors, brandingSaved, contrast, resolve, restoreBranding, useBranding,
  type Branding, type BrandingColors,
} from '../../utils/branding'
import { Button, Card } from '../ui'

const EMPTY: BrandingColors = {
  brandColor: null, brandColorDark: null, headerColor: null, headerColorDark: null, backgroundColor: null, backgroundColorDark: null,
}
const pick = (b: Branding | null): BrandingColors => (b ? {
  brandColor: b.brandColor, brandColorDark: b.brandColorDark, headerColor: b.headerColor,
  headerColorDark: b.headerColorDark, backgroundColor: b.backgroundColor, backgroundColorDark: b.backgroundColorDark,
} : EMPTY)

const ROWS: { light: keyof BrandingColors; dark: keyof BrandingColors; label: string; help: string; part: 'brand' | 'header' | 'page' }[] = [
  { light: 'brandColor', dark: 'brandColorDark', label: 'Color principal', help: 'Botones, enlaces, menú y días con turno.', part: 'brand' },
  { light: 'headerColor', dark: 'headerColorDark', label: 'Encabezado', help: 'La barra de arriba. Sin definir, usa el color principal.', part: 'header' },
  { light: 'backgroundColor', dark: 'backgroundColorDark', label: 'Fondo', help: 'El fondo de las páginas, detrás de las tarjetas.', part: 'page' },
]

/** «Apariencia» en Empresa: logo y colores para modo claro y oscuro. Lo cambia el dueño; los cambios se ven en vivo. */
export default function BrandingCard() {
  const { me } = useAuth()
  const isOwner = me?.role === 'OWNER'
  const { branding: saved, logoUrl } = useBranding()
  const [draft, setDraft] = useState<BrandingColors>(pick(saved))
  const [message, setMessage] = useState<{ ok: boolean; text: string } | null>(null)
  const [busy, setBusy] = useState(false)
  const loaded = useRef(saved != null)
  const fileRef = useRef<HTMLInputElement>(null)

  // La apariencia guardada puede llegar después de abrir la página
  useEffect(() => {
    if (!loaded.current && saved) { loaded.current = true; setDraft(pick(saved)) }
  }, [saved])
  // Vista previa en vivo en toda la app; al salir sin guardar vuelve la guardada
  useEffect(() => { if (isOwner) applyColors(draft) }, [draft, isOwner])
  useEffect(() => () => restoreBranding(), [])

  const dirty = JSON.stringify(draft) !== JSON.stringify(pick(saved))
  const light = resolve(draft, 'light'), dark = resolve(draft, 'dark')
  const warnings = [
    contrast(light.brand, '#ffffff') < 3 && 'Modo claro: con este color principal, el texto blanco de los botones se lee mal.',
    contrast(dark.brand, '#ffffff') < 3 && 'Modo oscuro: con este color principal, el texto blanco de los botones se lee mal.',
    contrast(light.page, light.text) < 4.5 && 'Modo claro: el fondo es muy oscuro para el texto negro de la página.',
    contrast(dark.page, dark.text) < 4.5 && 'Modo oscuro: el fondo es muy claro para el texto blanco de la página.',
  ].filter(Boolean) as string[]

  async function run(action: () => Promise<Branding>, ok: string) {
    setBusy(true)
    setMessage(null)
    try {
      const b = await action()
      await brandingSaved(b)
      setDraft(pick(b))
      setMessage({ ok: true, text: ok })
    } catch (err) {
      setMessage({ ok: false, text: err instanceof ApiError ? err.message : 'No se pudo guardar.' })
    } finally {
      setBusy(false)
    }
  }

  const save = () => run(() => api<Branding>('/company/branding', { method: 'PUT', body: JSON.stringify(draft) }), 'Apariencia guardada: ya la ve todo el personal.')

  function onFile(e: ChangeEvent<HTMLInputElement>) {
    const file = e.target.files?.[0]
    e.target.value = ''
    if (!file) return
    if (!['image/png', 'image/jpeg', 'image/webp'].includes(file.type)) { setMessage({ ok: false, text: 'El logo tiene que ser PNG, JPG o WebP.' }); return }
    if (file.size > 512 * 1024) { setMessage({ ok: false, text: 'La imagen no puede pesar más de 512 KB.' }); return }
    run(() => api<Branding>('/company/branding/logo', { method: 'PUT', body: file, headers: { 'Content-Type': file.type } }), 'Logo actualizado.')
  }

  return (
    <Card>
      <div className="mb-4">
        <h2 className="text-lg font-semibold">Apariencia</h2>
        <p className="text-sm text-slate-500">El logo y los colores de tu empresa, para todo el personal. Se puede elegir un color distinto para el modo claro y el oscuro.</p>
        {!isOwner && <p className="mt-2 rounded-md bg-slate-100 px-3 py-2 text-sm text-slate-600">Solo el dueño de la empresa puede cambiar la apariencia.</p>}
      </div>

      <div className="grid gap-6 lg:grid-cols-[1fr_minmax(0,22rem)]">
        <div className="space-y-6">
          <section>
            <h3 className="mb-2 font-medium">Logo</h3>
            <div className="flex flex-wrap items-center gap-3">
              <div className="flex h-14 w-48 items-center justify-center rounded-lg px-3" style={{ backgroundColor: light.header }}>
                {logoUrl ? <img src={logoUrl} alt="Logo actual" className="max-h-10 max-w-full object-contain" />
                  : <span className="text-sm font-bold tracking-wide" style={{ color: light.headerText }}>Shift Manager</span>}
              </div>
              {isOwner && (
                <div className="flex flex-wrap gap-2">
                  <input ref={fileRef} type="file" accept="image/png,image/jpeg,image/webp" className="hidden" onChange={onFile} />
                  <button type="button" disabled={busy} onClick={() => fileRef.current?.click()}
                          className="rounded-md border border-slate-300 px-3 py-1.5 text-sm font-medium hover:bg-slate-100 disabled:opacity-50">
                    {logoUrl ? 'Cambiar logo' : 'Subir logo'}
                  </button>
                  {logoUrl && (
                    <button type="button" disabled={busy} onClick={() => run(() => api<Branding>('/company/branding/logo', { method: 'DELETE' }), 'Logo quitado.')}
                            className="rounded-md px-3 py-1.5 text-sm font-medium text-red-700 hover:bg-red-50 disabled:opacity-50">Quitar</button>
                  )}
                </div>
              )}
            </div>
            <p className="mt-1.5 text-xs text-slate-500">PNG, JPG o WebP, hasta 512 KB. Se ve mejor horizontal y con fondo transparente. Reemplaza a «Shift Manager» en el encabezado y en la pestaña del navegador.</p>
          </section>

          <section>
            <h3 className="mb-2 font-medium">Colores</h3>
            <div className="overflow-hidden rounded-lg border border-slate-200">
              <div className="grid grid-cols-[1fr_auto_auto] gap-x-3 border-b border-slate-200 bg-slate-50 px-3 py-2 text-xs font-semibold uppercase tracking-wide text-slate-500">
                <span />
                <span className="w-32 text-center">Modo claro</span>
                <span className="w-32 text-center">Modo oscuro</span>
              </div>
              {ROWS.map((r) => (
                <div key={r.label} className="grid grid-cols-[1fr_auto_auto] items-center gap-x-3 border-b border-slate-100 px-3 py-3 last:border-b-0">
                  <div className="min-w-0">
                    <p className="font-medium">{r.label}</p>
                    <p className="text-xs text-slate-500">{r.help}</p>
                  </div>
                  <ColorInput value={draft[r.light]} shown={r.part === 'brand' ? light.brand : r.part === 'header' ? light.header : light.page}
                              disabled={!isOwner} label={`${r.label}, modo claro`} onChange={(v) => setDraft({ ...draft, [r.light]: v })} />
                  <ColorInput value={draft[r.dark]} shown={r.part === 'brand' ? dark.brand : r.part === 'header' ? dark.header : dark.page}
                              disabled={!isOwner} label={`${r.label}, modo oscuro`} onChange={(v) => setDraft({ ...draft, [r.dark]: v })}
                              inherits={r.part !== 'page' && draft[r.light] != null} />
                </div>
              ))}
            </div>
            <p className="mt-1.5 text-xs text-slate-500">El texto del encabezado se pone blanco o negro solo, según el color. Mientras elegís, la app ya se ve con los colores nuevos; nadie más los ve hasta que guardes.</p>
          </section>

          {warnings.length > 0 && (
            <ul className="space-y-1 rounded-lg border border-amber-200 bg-amber-50 px-3 py-2 text-sm text-amber-800">
              {warnings.map((w) => <li key={w}>{w}</li>)}
            </ul>
          )}
          {message && (
            <p role="status" className={`rounded-lg border px-3 py-2 text-sm ${message.ok ? 'border-green-200 bg-green-50 text-green-700' : 'border-red-200 bg-red-50 text-red-700'}`}>{message.text}</p>
          )}
          {isOwner && (
            <div className="flex flex-wrap items-center gap-3">
              <Button type="button" disabled={busy || !dirty} onClick={save}>{busy ? 'Guardando…' : 'Guardar apariencia'}</Button>
              {dirty && <button type="button" onClick={() => setDraft(pick(saved))} className="text-sm font-medium text-slate-600 hover:underline">Descartar cambios</button>}
              {Object.values(draft).some((v) => v != null) && (
                <button type="button" onClick={() => setDraft(EMPTY)} className="text-sm font-medium text-indigo-600 hover:underline">Volver a los colores de la app</button>
              )}
            </div>
          )}
        </div>

        <section aria-label="Vista previa">
          <h3 className="mb-2 font-medium">Vista previa</h3>
          <div className="space-y-3">
            <Preview mode="Modo claro" c={light} logoUrl={logoUrl} company={me?.companyName ?? ''} border="#e5e7eb" muted="#6b7280" />
            <Preview dark mode="Modo oscuro" c={dark} logoUrl={logoUrl} company={me?.companyName ?? ''} border="#2f2f33" muted="#9ca3af" />
          </div>
        </section>
      </div>
    </Card>
  )
}

/** Selector de color con «Por defecto» (null) y botón para volver a él. */
function ColorInput({ value, shown, onChange, disabled, label, inherits = false }: {
  value: string | null; shown: string; onChange: (v: string | null) => void; disabled: boolean; label: string; inherits?: boolean
}) {
  return (
    <div className="flex w-32 flex-col items-center gap-0.5">
      <div className="flex items-center gap-1">
        <input type="color" aria-label={label} value={value ?? shown} disabled={disabled} onChange={(e) => onChange(e.target.value)}
               className="h-9 w-12 cursor-pointer rounded border border-slate-300 bg-surface p-0.5 disabled:cursor-default" />
        {value != null && !disabled && (
          <button type="button" aria-label={`${label}: volver al color por defecto`} title="Volver al color por defecto" onClick={() => onChange(null)}
                  className="rounded p-1 text-slate-400 hover:bg-slate-100 hover:text-slate-700">✕</button>
        )}
      </div>
      <span className="text-[11px] tabular-nums text-slate-500">{value ? value.toUpperCase() : inherits ? 'Como el claro' : 'Por defecto'}</span>
    </div>
  )
}

/** Miniatura de la app con los colores elegidos (encabezado, fondo, tarjeta, botón y enlace). */
function Preview({ mode, c, logoUrl, company, border, muted, dark = false }: {
  dark?: boolean; mode: string; c: ReturnType<typeof resolve>; logoUrl: string | null; company: string; border: string; muted: string
}) {
  return (
    <figure className="overflow-hidden rounded-lg border border-slate-300 text-xs shadow-sm">
      <div className="flex items-center gap-2 px-3 py-2" style={{ backgroundColor: c.header, color: c.headerText }}>
        {logoUrl ? <img src={logoUrl} alt="" className="h-5 max-w-24 object-contain" /> : <span className="font-bold">Shift Manager</span>}
        <span className="truncate opacity-80">{company}</span>
      </div>
      <div className="space-y-2 p-3" style={{ backgroundColor: c.page }}>
        <div className="rounded-md p-2.5" style={{ backgroundColor: c.surface, border: `1px solid ${border}`, color: c.text }}>
          <p className="font-semibold">Tus próximos turnos</p>
          <p style={{ color: muted }}>Mañana · 08:00 – 16:00</p>
          <div className="mt-2 flex items-center gap-2">
            <span className="rounded px-2 py-1 font-medium text-white" style={{ backgroundColor: c.brand }}>Botón</span>
            <span className="font-medium" style={{ color: dark ? `color-mix(in oklab, ${c.brand} 65%, white)` : c.brand }}>Enlace</span>
          </div>
        </div>
      </div>
      <figcaption className="border-t border-slate-200 bg-slate-50 px-3 py-1 text-[11px] font-medium text-slate-500">{mode}</figcaption>
    </figure>
  )
}
