import type { AuditEntry } from '../types/schedule'
import { formatDate } from './format'

/** Textos del historial de calendarios y sucursales (audit_logs). */
export const actionLabels: Record<string, string> = {
  SCHEDULE_CREATED: 'Calendario creado',
  SCHEDULE_PUBLISHED: 'Publicado',
  SHIFT_CREATED: 'Turno agregado',
  SHIFT_UPDATED: 'Turno modificado',
  SHIFT_DELETED: 'Turno quitado',
  SHIFTS_COPIED: 'Turnos copiados',
  BRANCH_CREATED: 'Sucursal creada',
  COMPANY_BRANDING_UPDATED: 'Colores de la empresa cambiados',
  COMPANY_LOGO_UPDATED: 'Logo de la empresa cambiado',
  COMPANY_LOGO_REMOVED: 'Logo de la empresa quitado',
  BRANCH_UPDATED: 'Datos de la sucursal modificados',
  BRANCH_DEACTIVATED: 'Sucursal desactivada',
  BRANCH_ACTIVATED: 'Sucursal reactivada',
  EMPLOYEE_TRANSFERRED_IN: 'Ingreso por traslado',
  EMPLOYEE_TRANSFERRED_OUT: 'Egreso por traslado',
}

export function describeChange(e: AuditEntry) {
  if (!e.details) return null
  try {
    const d = JSON.parse(e.details) as Record<string, unknown>
    if (d.employee && d.to) return `${d.employee}: ${d.from} → ${d.to} desde el ${formatDate(String(d.startDate))}`
    if (d.name && d.address !== undefined) return `${d.name}${d.address && d.address !== '—' ? ` · ${d.address}` : ''}`
    if (d.name) return String(d.name)
    if (d.before && d.after) return `${d.before} → ${d.after}`
    if (d.after) return String(d.after)
    if (d.before) return String(d.before)
    if (d.version) return `Versión ${d.version} · ${d.shifts} turnos`
    if (d.created) return `${d.created} turnos (${d.from} a ${d.to} → ${d.target})${d.sourceBranch ? ` desde ${d.sourceBranch}, como vacantes` : ''}`
    return null
  } catch { return null }
}
