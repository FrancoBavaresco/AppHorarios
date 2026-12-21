import { Link } from 'react-router-dom'
import { Card } from '../../components/ui'
import { useAuth } from '../../hooks/useAuth'
import ManagerPanel from './ManagerPanel'
import { roleLabel } from '../../components/EmployeeBadges'
import { manages } from '../../types/auth'
import PersonalPanel from './PersonalPanel'

export default function DashboardPage() {
  const { me } = useAuth()
  if (!me) return null
  const isManager = manages(me.role)

  return (
    <div className="space-y-6">
      {/* El empleado ve el saludo dentro de su tarjeta principal, junto a su próximo turno. */}
      {isManager && (
        <div>
          <h1 className="text-2xl font-bold">Hola, {me.firstName}</h1>
          <p className="text-slate-600">{me.companyName} · {roleLabel(me.role)}</p>
        </div>
      )}
      <PersonalPanel isManager={isManager} />
      {isManager && <ManagerPanel />}
      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
        {isManager && (
          <Card>
            <h2 className="font-semibold">Sucursales y horarios</h2>
            <p className="mt-1 text-sm text-slate-500">Planificá, copiá y exportá los calendarios de cada sucursal. <Link to="/branches" className="font-medium text-indigo-600 hover:underline">Ir a sucursales</Link></p>
          </Card>
        )}
        <Card>
          <h2 className="font-semibold">Compañeros</h2>
          <p className="mt-1 text-sm text-slate-500">Consultá el horario de tu equipo por sucursal, persona y fecha. <Link to="/team" className="font-medium text-indigo-600 hover:underline">Ver compañeros</Link></p>
        </Card>
        <Card>
          <h2 className="font-semibold">Estadísticas</h2>
          <p className="mt-1 text-sm text-slate-500">Horas programadas, registradas y extras del mes. <Link to="/statistics" className="font-medium text-indigo-600 hover:underline">Ver estadísticas</Link> · <Link to="/hours" className="font-medium text-indigo-600 hover:underline">Horas extras</Link></p>
        </Card>
      </div>
    </div>
  )
}
