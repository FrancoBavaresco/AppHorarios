/** Lo que necesitan las pantallas para no quedar vacías: una empresa nueva con dueño, encargado, empleados y un mes publicado. */
export interface Seed { tokens: { OWNER: string; MANAGER: string; EMPLOYEE: string }; employee: number; branch: number; schedule: number }

const API = 'http://localhost:8080/api'

async function call(method: string, path: string, token?: string, body?: unknown) {
  const res = await fetch(API + path, {
    method,
    headers: { 'Content-Type': 'application/json', ...(token ? { Authorization: `Bearer ${token}` } : {}) },
    body: body === undefined ? undefined : JSON.stringify(body),
  })
  const text = await res.text()
  if (!res.ok) throw new Error(`${method} ${path} ⇒ ${res.status} ${text}`)
  return text ? JSON.parse(text) : null
}

export default async function seed() {
  const run = Date.now().toString(36)
  const zone = 'America/Argentina/Buenos_Aires'
  const owner: string = (await call('POST', '/auth/register', undefined, {
    companyName: `Pantallas ${run}`, timeZone: zone, firstName: 'Delia', lastName: 'Dueña', email: `duena-${run}@prueba.test`, password: 'Prueba-1234',
  })).accessToken
  const hire = async (firstName: string, role: string) => {
    const c = await call('POST', '/employees', owner, { firstName, lastName: 'Prueba', email: `${firstName.toLowerCase()}-${run}@prueba.test`, role })
    const token = c.invitation.inviteUrl.split('/').pop()
    return { id: c.employee.id as number, token: (await call('POST', `/invitations/${token}/accept`, undefined, { password: 'Empleado-123' })).accessToken as string }
  }
  const manager = await hire('Mario', 'MANAGER')
  const ana = await hire('Ana', 'EMPLOYEE')
  const beto = await hire('Beto', 'EMPLOYEE')
  const branch: number = (await call('GET', '/branches', owner))[0].id

  const today = new Intl.DateTimeFormat('en-CA', { timeZone: zone }).format(new Date())
  const [year, month] = today.split('-').map(Number)
  const day = (d: number) => `${today.slice(0, 8)}${String(d).padStart(2, '0')}`
  const schedule: number = (await call('POST', '/schedules', owner, { branchId: branch, year, month })).schedule.id
  const last = new Date(year, month, 0).getDate()
  for (let d = 1; d <= last; d += 2) {
    await call('POST', `/schedules/${schedule}/shifts`, owner, { membershipId: d % 4 === 1 ? ana.id : beto.id, workDate: day(d), startTime: '09:00', endTime: '17:00' })
  }
  await call('POST', `/schedules/${schedule}/publish`, owner, {})

  const inDays = (n: number) => new Date(Date.parse(today) + n * 864e5).toISOString().slice(0, 10)
  const period = await call('POST', '/vacations/periods', owner, { name: 'Verano', startsOn: inDays(40), endsOn: inDays(100) })
  await call('POST', '/vacations', ana.token, { periodId: period.id, startsOn: inDays(45), endsOn: inDays(50) })
  await call('POST', '/absences/report', beto.token, { kind: 'SICK', startsOn: today, endsOn: today })

  const data: Seed = { tokens: { OWNER: owner, MANAGER: manager.token, EMPLOYEE: ana.token }, employee: ana.id, branch, schedule }
  process.env.SCREENS_SEED = JSON.stringify(data)
}
