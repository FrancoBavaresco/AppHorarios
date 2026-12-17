const dateFmt = new Intl.DateTimeFormat('es-AR', { dateStyle: 'medium' })
const dateTimeFmt = new Intl.DateTimeFormat('es-AR', { dateStyle: 'medium', timeStyle: 'short' })

/** Fechas "YYYY-MM-DD" se muestran sin conversión de zona horaria. */
export function formatDate(iso: string | null | undefined): string {
  if (!iso) return '—'
  const [y, m, d] = iso.split('-').map(Number)
  return dateFmt.format(new Date(y, m - 1, d))
}

export const formatDateTime = (iso: string) => dateTimeFmt.format(new Date(iso))

export const fullName = (p: { firstName: string; lastName: string }) => `${p.firstName} ${p.lastName}`
