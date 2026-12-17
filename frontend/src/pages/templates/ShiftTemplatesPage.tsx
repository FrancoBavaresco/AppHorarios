import ShiftTypesCard from '../../components/schedule/ShiftTypesCard'

/** Pestaña «Horarios»: plantillas de horario de la empresa (corridas, cortadas y francos) con nombre propio. */
export default function ShiftTemplatesPage() {
  return (
    <div className="max-w-3xl space-y-4">
      <div>
        <h1 className="text-2xl font-bold">Horarios</h1>
        <p className="text-sm text-slate-500">
          Plantillas para cargar los calendarios rápido. Ponele el nombre que quieras (p. ej. «Apertura», «Cierre», «Cortado mediodía»),
          el horario de entrada y salida y, si es cortado, los dos tramos. En la grilla se asignan con un toque o con las teclas 1 a 9.
        </p>
      </div>
      <ShiftTypesCard />
    </div>
  )
}
