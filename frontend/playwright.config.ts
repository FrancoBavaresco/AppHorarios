import { defineConfig, devices } from '@playwright/test'

/**
 * Pruebas de pantallas (`npm run test:screens`): abren la app compilada con un navegador de verdad. Necesitan el backend
 * en el puerto 8080 con una base cualquiera (crean su propia empresa). Usan el navegador ya instalado, no bajan otro.
 */
const channel = process.env.CI || process.platform !== 'win32' ? 'chrome' : 'msedge'

export default defineConfig({
  testDir: 'e2e',
  globalSetup: './e2e/seed.ts',
  fullyParallel: true,
  workers: 3,
  retries: process.env.CI ? 1 : 0,
  reporter: process.env.CI ? [['list'], ['html', { open: 'never' }]] : 'list',
  use: { baseURL: 'http://localhost:5173', locale: 'es-AR', timezoneId: 'America/Argentina/Buenos_Aires', channel, screenshot: 'only-on-failure' },
  projects: [
    { name: 'computadora', use: { viewport: { width: 1280, height: 800 } } },
    { name: 'celular', use: { ...devices['Pixel 7'], channel } },
  ],
  webServer: { command: 'npm run preview -- --port 5173 --strictPort', url: 'http://localhost:5173', reuseExistingServer: !process.env.CI },
})
