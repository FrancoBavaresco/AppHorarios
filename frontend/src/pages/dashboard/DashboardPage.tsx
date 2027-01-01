import { useAuth } from '../../hooks/useAuth'
import { manages } from '../../types/auth'
import ManagerPanel from './ManagerPanel'
import PersonalPanel from './PersonalPanel'

/** Inicio: el dueño y el encargado ven el resumen de la empresa; el empleado, su próximo turno y lo suyo. */
export default function DashboardPage() {
  const { me } = useAuth()
  if (!me) return null
  return manages(me.role) ? <ManagerPanel /> : <PersonalPanel />
}
