import { useEffect } from 'react'
import SpecialHoursCard from '../../components/branch/SpecialHoursCard'
import ShiftTypesCard from '../../components/schedule/ShiftTypesCard'
import { useAuth } from '../../hooks/useAuth'
import { markTemplatesSeen } from '../../utils/firstSteps'

/** Pestaña «Plantillas»: plantillas de horario de la empresa (corridas, cortadas y francos) con nombre propio. */
export default function ShiftTemplatesPage() {
  const companyId = useAuth().me?.companyId
  useEffect(() => { if (companyId != null) markTemplatesSeen(companyId) }, [companyId])
  return (
    <div className="max-w-3xl space-y-4">
      <div>
        <h1 className="text-2xl font-bold">Plantillas</h1>
        <p className="text-sm text-slate-500">
          Turnos tipo para cargar los horarios rápido. Ponele el nombre que quieras (p. ej. «Apertura», «Cierre», «Cortado mediodía»),
          el horario de entrada y salida y, si es cortado, los dos tramos. En la grilla se asignan con un toque o con las teclas 1 a 9.
        </p>
      </div>
      <ShiftTypesCard />
      <SpecialHoursCard />
    </div>
  )
}
