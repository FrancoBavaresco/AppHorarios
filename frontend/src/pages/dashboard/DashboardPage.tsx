import { Link } from 'react-router-dom'
import { Card } from '../../components/ui'
import { useAuth } from '../../hooks/useAuth'
import ManagerPanel from './ManagerPanel'
import { manages } from '../../types/auth'
import PersonalPanel from './PersonalPanel'

/** Inicio: el dueño y el encargado ven el resumen de la empresa; el empleado, su próximo turno y lo suyo. */
export default function DashboardPage() {
  const { me } = useAuth()
  if (!me) return null
  if (manages(me.role)) return <ManagerPanel />

  return (
    <div className="space-y-6">
      {/* El empleado ve el saludo dentro de su tarjeta principal, junto a su próximo turno. */}
      <PersonalPanel />
      <div className="grid gap-4 sm:grid-cols-2">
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
