import type { Role } from '../types/auth'
import type { EmployeeStatus } from '../types/employee'

const statusStyles: Record<EmployeeStatus, string> = {
  ACTIVE: 'bg-green-50 text-green-700 ring-green-200',
  INVITED: 'bg-amber-50 text-amber-800 ring-amber-200',
  INACTIVE: 'bg-slate-100 text-slate-600 ring-slate-200',
}
const statusLabels: Record<EmployeeStatus, string> = { ACTIVE: 'Activo', INVITED: 'Invitado', INACTIVE: 'De baja' }

export function StatusBadge({ status }: { status: EmployeeStatus }) {
  return (
    <span className={`inline-flex rounded-full px-2 py-0.5 text-xs font-medium ring-1 ring-inset ${statusStyles[status]}`}>
      {statusLabels[status]}
    </span>
  )
}

export const roleLabel = (r: Role) => (r === 'OWNER' ? 'Dueño' : r === 'MANAGER' ? 'Encargado' : 'Empleado')
