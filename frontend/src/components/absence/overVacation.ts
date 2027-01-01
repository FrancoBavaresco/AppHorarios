import { ApiError } from '../../services/api'
import { confirmAction } from '../confirm'

/**
 * Guarda una ausencia confirmada. Si cae en vacaciones aprobadas, el servidor lo avisa (ON_VACATION) y se pregunta antes
 * de descontarle esos días. Responde false si la persona prefirió volver.
 */
export async function savingOverVacation(save: (overVacation: boolean) => Promise<unknown>): Promise<boolean> {
  try {
    await save(false)
  } catch (err) {
    if (!(err instanceof ApiError) || err.code !== 'ON_VACATION') throw err
    if (!(await confirmAction({ title: 'Tiene vacaciones esos días', text: err.message, action: 'Registrar la ausencia' }))) return false
    await save(true)
  }
  return true
}
