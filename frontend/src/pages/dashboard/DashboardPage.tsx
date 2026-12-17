import { Link } from 'react-router-dom'
import { Card } from '../../components/ui'
import { useAuth } from '../../hooks/useAuth'
import ManagerPanel from './ManagerPanel'

export default function DashboardPage() {
  const { me } = useAuth()
  if (!me) return null
  const isManager = me.role === 'MANAGER'

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-bold">Hola, {me.firstName}</h1>
        <p className="text-slate-600">{me.companyName} · {isManager ? 'Encargado' : 'Empleado'}</p>
      </div>
      {isManager && <ManagerPanel />}
      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
        <Card>
          <h2 className="font-semibold">Horarios</h2>
          {isManager
            ? <p className="mt-1 text-sm text-slate-500">Planificá y publicá los calendarios mensuales. <Link to="/schedules" className="font-medium text-indigo-600 hover:underline">Ir a horarios</Link></p>
            : <p className="mt-1 text-sm text-slate-500">Tu calendario mensual y semanal — disponible en la Fase 4.</p>}
        </Card>
        <Card>
          <h2 className="font-semibold">Intercambios</h2>
          <p className="mt-1 text-sm text-slate-500">Solicitudes de cambio de turno — disponible en la Fase 4.</p>
        </Card>
        <Card>
          <h2 className="font-semibold">Estadísticas</h2>
          <p className="mt-1 text-sm text-slate-500">Horas programadas, registradas y extras — disponible en la Fase 5.</p>
        </Card>
      </div>
    </div>
  )
}
