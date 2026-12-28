import type { StatsSummary } from '../../types/hours'
import { differenceTone, notRecorded } from '../../utils/stats'

function Tile({ label, value, unit, hint, tone }: { label: string; value: number; unit?: string; hint?: string; tone?: string }) {
  return (
    <div className="rounded-xl border border-slate-200 bg-surface p-4">
      <p className="text-xs font-medium uppercase tracking-wide text-slate-500">{label}</p>
      <p className={`mt-1 text-2xl font-bold tabular-nums ${tone ?? ''}`}>{value}{unit && <span className="ml-0.5 text-base font-semibold text-slate-500">{unit}</span>}</p>
      {hint && <p className="mt-0.5 text-xs text-slate-500">{hint}</p>}
    </div>
  )
}

const signed = (v: number) => (v > 0 ? `+${v}` : `${v}`)

/** Indicadores RF-08. Programadas y registradas siempre separadas: no son lo mismo. */
export default function StatTiles({ s, expectedHours, pendingOvertime }: { s: StatsSummary; expectedHours?: number | null; pendingOvertime?: string }) {
  return (
    <div className="space-y-3">
      <div className="grid grid-cols-2 gap-3 md:grid-cols-4">
        <Tile label="Horas programadas" value={s.scheduledHours} unit="h"
              hint={`${s.scheduledHoursToDate} h hasta hoy${expectedHours != null ? ` · esperadas ${expectedHours} h` : ''}`} />
        <Tile label="Horas registradas" value={s.workedHours} unit="h"
              hint={s.unrecordedShifts ? `${s.unrecordedShifts} turno(s) sin registrar` : s.absentShifts ? `Más ${s.absentHours} h de ausencias` : 'Todo lo ocurrido está registrado'} />
        <div className="rounded-xl border border-slate-200 bg-surface p-4">
          <p className="text-xs font-medium uppercase tracking-wide text-slate-500">Diferencia</p>
          <p className={`mt-1 text-2xl font-bold tabular-nums ${differenceTone(s)}`}>
            {notRecorded(s) ? '—' : <>{signed(s.differenceHours)}<span className="ml-0.5 text-base font-semibold text-slate-500">h</span></>}
          </p>
          <p className="mt-0.5 text-xs text-slate-500">{s.unrecordedShifts
            ? `${s.unrecordedShifts === 1 ? 'Falta registrar 1 turno' : `Faltan registrar ${s.unrecordedShifts} turnos`}${notRecorded(s) ? '' : ': todavía es parcial'}`
            : s.absentShifts ? `Incluye ${s.absentHours} h de ${s.absentShifts === 1 ? '1 turno' : `${s.absentShifts} turnos`} de ausencia` : 'Registradas − programadas hasta hoy'}</p>
        </div>
        <Tile label="Horas extras" value={s.overtimeHours} unit="h" hint={pendingOvertime ?? 'Aprobadas'} />
      </div>
      <dl className="grid grid-cols-2 gap-x-6 gap-y-1 rounded-xl border border-slate-200 bg-surface px-4 py-3 text-sm sm:grid-cols-4">
        <div className="flex justify-between"><dt className="text-slate-500">Turnos</dt><dd className="font-semibold tabular-nums">{s.shifts}</dd></div>
        <div className="flex justify-between"><dt className="text-slate-500">Días programados</dt><dd className="font-semibold tabular-nums">{s.scheduledDays}</dd></div>
        <div className="flex justify-between"><dt className="text-slate-500">Días trabajados</dt><dd className="font-semibold tabular-nums">{s.workedDays}</dd></div>
        <div className="flex justify-between"><dt className="text-slate-500">Francos</dt><dd className="font-semibold tabular-nums">{s.daysOff}</dd></div>
        {s.absentShifts > 0 && <div className="flex justify-between"><dt className="text-slate-500">Turnos ausente</dt><dd className="font-semibold tabular-nums">{s.absentShifts}</dd></div>}
      </dl>
    </div>
  )
}
