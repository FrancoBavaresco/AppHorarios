import { expect, test, type Page } from '@playwright/test'
import { readFileSync } from 'node:fs'
import type { Seed } from './seed.ts'

/** Los datos de seed.ts; se leen al correr cada prueba porque al armar la lista todavía no existen. */
const seed = (): Seed => JSON.parse(process.env.SCREENS_SEED!)
const real = (path: string) => path.replace(/\{(\w+)\}/, (_, k: 'employee' | 'branch' | 'schedule') => String(seed()[k]))
const FAKE = 'inventado'

/** Cada ruta de App.tsx y dónde abrirla. Una pantalla nueva se agrega acá (la última prueba lo exige). */
const PUBLIC: Record<string, string> = {
  '/login': '/login', '/register': '/register', '/forgot': '/forgot', '/privacy': '/privacy', '/admin/*': '/admin',
  '/invite/:token': `/invite/${FAKE}`, '/reset/:token': `/reset/${FAKE}`, '/verify/:token': `/verify/${FAKE}`, '/join/:code': `/join/${FAKE}`,
}
const EVERYONE: Record<string, string> = {
  '/': '/', account: '/account', team: '/team', swaps: '/swaps', hours: '/hours', absences: '/absences', vacations: '/vacations', statistics: '/statistics',
}
const EMPLOYEE: Record<string, string> = { 'my-schedule': '/my-schedule' }
const MANAGERS: Record<string, string> = {
  employees: '/employees', 'employees/new': '/employees/new', 'employees/:id': '/employees/{employee}',
  branches: '/branches', 'branches/:id': '/branches/{branch}',
  schedules: '/schedules', 'schedules/:id': '/schedules/{schedule}',
  settings: '/settings', templates: '/templates', alerts: '/alerts',
}

/** Anota todo lo que el navegador considera un error: excepciones, consola (incluye bloqueos de seguridad) y pedidos fallidos. */
function watch(page: Page, allow4xx = false) {
  const problems: string[] = []
  page.on('pageerror', (e) => problems.push(`excepción: ${e.message}`))
  page.on('console', (m) => { if (m.type() === 'error' && !m.text().startsWith('Failed to load resource')) problems.push(`consola: ${m.text()}`) })
  page.on('response', (r) => { if (r.status() >= (allow4xx ? 500 : 400)) problems.push(`${r.status()} en ${new URL(r.url()).pathname}`) })
  return problems
}

/** La pantalla terminó de cargar, es la pedida, tiene contenido y no se sale del ancho. */
async function looksRight(page: Page, path: string, problems: string[]) {
  await page.waitForLoadState('networkidle')
  await expect(page.getByText('Cargando…')).toHaveCount(0)
  await expect(page.getByText('No se pudo abrir esta pantalla')).toHaveCount(0)
  await expect(page.locator('h1').first()).toBeVisible()
  expect(new URL(page.url()).pathname).toBe(path)
  expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth), 'se sale del ancho').toBeLessThanOrEqual(0)
  expect(problems).toEqual([])
}

for (const path of Object.values(PUBLIC)) {
  test(`sin sesión ${path}`, async ({ page }) => {
    const problems = watch(page, path.endsWith(FAKE))
    await page.goto(path)
    await looksRight(page, path, problems)
  })
}

for (const role of ['OWNER', 'MANAGER', 'EMPLOYEE'] as const) {
  test.describe(role, () => {
    test.beforeEach(async ({ page }) => {
      await page.addInitScript((t) => localStorage.setItem('sm.token', t), seed().tokens[role])
    })

    for (const path of Object.values({ ...EVERYONE, ...(role === 'EMPLOYEE' ? EMPLOYEE : MANAGERS) })) {
      test(`abre ${path}`, async ({ page }) => {
        const problems = watch(page)
        await page.goto(real(path))
        await looksRight(page, real(path), problems)
      })
    }

    // Yendo de una pantalla a otra sin recargar: así se trabó Estadísticas
    test('recorre el menú', async ({ page, isMobile }) => {
      const problems = watch(page)
      await page.goto('/')
      await page.waitForLoadState('networkidle')
      const menu = page.getByRole('navigation', { name: 'Principal' })
      const burger = page.locator('[aria-controls="mobile-menu"]')
      const open = async () => { if (isMobile && (await burger.getAttribute('aria-expanded')) === 'false') await burger.click() }
      const visited = new Set<string>()
      const groups = isMobile ? [null] : [null, ...(await menu.getByRole('button').allTextContents())]
      for (const g of groups) {
        const show = async () => { await open(); if (g) await menu.getByRole('button', { name: g }).click() }
        await show()
        const paths = await menu.getByRole('link').evaluateAll((all) => all.map((a) => a.getAttribute('href')!))
        await page.keyboard.press('Escape')
        for (const path of paths.filter((p) => !visited.has(p))) {
          visited.add(path)
          await show()
          // Solo los visibles: el menú de computadora y el del celular están los dos en la página
          await menu.getByRole('link').and(page.locator(`a[href="${path}"]`)).first().click()
          await expect(page).toHaveURL(path)
          await looksRight(page, path, problems)
        }
      }
      expect(visited.size).toBeGreaterThan(5)
    })
  })
}

test('un empleado no entra a las pantallas de encargados', async ({ page }) => {
  await page.addInitScript((t) => localStorage.setItem('sm.token', t), seed().tokens.EMPLOYEE)
  for (const path of Object.values(MANAGERS)) {
    await page.goto(real(path))
    await expect(page).toHaveURL('/')
  }
})

test('todas las rutas de la app están en esta lista', () => {
  const app = readFileSync(new URL('../src/App.tsx', import.meta.url), 'utf8')
  const routes = [...app.matchAll(/<Route path="([^"]+)"/g)].map((m) => m[1]).filter((p) => p !== '*')
  expect(Object.keys({ ...PUBLIC, ...EVERYONE, ...EMPLOYEE, ...MANAGERS }).sort()).toEqual([...routes, '/'].sort())
})
