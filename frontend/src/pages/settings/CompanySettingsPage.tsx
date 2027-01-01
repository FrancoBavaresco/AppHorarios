import { useEffect, useState, type FormEvent } from 'react'
import ShortcutCards from '../../components/dashboard/ShortcutCards'
import { useAuth } from '../../hooks/useAuth'
import { Alert, Button, Card, Field, Tabs } from '../../components/ui'
import BrandingCard from '../../components/settings/BrandingCard'
import OwnerCard from '../../components/settings/OwnerCard'
import { api, ApiError } from '../../services/api'
import type { Company } from '../../types/auth'
import { zoneOptions } from '../../utils/timezones'

export default function CompanySettingsPage() {
  const isOwner = useAuth().me?.role === 'OWNER'
  const [tab, setTab] = useState<'data' | 'look' | 'owner'>('data')
  const [company, setCompany] = useState<Company | null>(null)
  const [errors, setErrors] = useState<Record<string, string>>({})
  const [message, setMessage] = useState<{ ok: boolean; text: string } | null>(null)
  const [busy, setBusy] = useState(false)

  useEffect(() => {
    api<Company>('/company').then(setCompany).catch(() => setMessage({ ok: false, text: 'No se pudo cargar la empresa.' }))
  }, [])

  if (!company) return message ? <Alert>{message.text}</Alert> : <p className="text-slate-500">Cargando…</p>

  const set = (k: keyof Company) => (e: { target: { value: string } }) => setCompany({ ...company, [k]: e.target.value })

  async function onSubmit(e: FormEvent) {
    e.preventDefault()
    if (!company) return
    setBusy(true)
    setMessage(null)
    setErrors({})
    try {
      setCompany(await api<Company>('/company', { method: 'PUT', body: JSON.stringify(company) }))
      setMessage({ ok: true, text: 'Cambios guardados.' })
    } catch (err) {
      if (err instanceof ApiError) {
        setErrors(err.fieldErrors)
        setMessage({ ok: false, text: err.message })
      }
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="max-w-5xl space-y-4">
      <h1 className="text-2xl font-bold">Empresa</h1>
      {/* La apariencia y el dueño solo los maneja el dueño: el encargado ve directamente los datos */}
      {isOwner && <Tabs label="Empresa" value={tab} onChange={setTab} tabs={[['data', 'Datos'], ['look', 'Logo y colores'], ['owner', 'Dueño']]} />}
      {tab === 'data' && <><Card className="max-w-2xl">
        <form onSubmit={onSubmit} className="space-y-4" noValidate>
          {message && (message.ok
            ? <div role="status" className="rounded-lg border border-green-200 bg-green-50 px-3 py-2 text-sm text-green-700">{message.text}</div>
            : <Alert>{message.text}</Alert>)}
          <Field label="Nombre" name="name" value={company.name} onChange={set('name')} error={errors.name} required />
          <Field label="Razón social (opcional)" name="legalName" value={company.legalName ?? ''} onChange={set('legalName')} error={errors.legalName} />
          <div className="space-y-1">
            <label htmlFor="timeZone" className="block text-sm font-medium text-slate-700">Zona horaria</label>
            <select id="timeZone" value={company.timeZone} onChange={set('timeZone')}
                    className="block w-full rounded-lg border border-slate-300 bg-surface px-3 py-2 text-sm">
              {zoneOptions(company.timeZone).map((tz) => <option key={tz} value={tz}>{tz}</option>)}
            </select>
          </div>
          <div className="grid gap-4 sm:grid-cols-2">
            <Field label="Correo de contacto" name="contactEmail" type="email" value={company.contactEmail ?? ''} onChange={set('contactEmail')} error={errors.contactEmail} />
            <Field label="Teléfono" name="phone" value={company.phone ?? ''} onChange={set('phone')} error={errors.phone} />
          </div>
          <Field label="Dirección" name="address" value={company.address ?? ''} onChange={set('address')} error={errors.address} />
          <Button type="submit" disabled={busy}>{busy ? 'Guardando…' : 'Guardar'}</Button>
        </form>
      </Card>
      <ShortcutCards title="Otras configuraciones" items={[
        { to: '/branches', icon: 'building', title: 'Sucursales', text: 'Locales, apertura y cierre' },
        { to: '/templates', icon: 'sun', title: 'Plantillas', text: 'Turnos tipo, festivos y días cerrados' },
      ]} /></>}
      {/* Queda montada para no perder los colores sin guardar al cambiar de pestaña */}
      {isOwner && <div className={tab === 'look' ? '' : 'hidden'}><BrandingCard /></div>}
      {tab === 'owner' && <OwnerCard />}
    </div>
  )
}
