import tailwindcss from '@tailwindcss/vite'
import react from '@vitejs/plugin-react'
import { existsSync, readFileSync } from 'node:fs'
import { defineConfig } from 'vite'

// La vista previa usa la misma Content-Security-Policy que producción, para que un bloqueo se vea antes de publicar
const caddyfile = new URL('../deploy/Caddyfile', import.meta.url)
const csp = existsSync(caddyfile) ? /Content-Security-Policy "([^"]+)"/.exec(readFileSync(caddyfile, 'utf8'))?.[1] : undefined

export default defineConfig({
  plugins: [react(), tailwindcss()],
  preview: { headers: csp ? { 'Content-Security-Policy': csp } : {} },
  server: {
    port: 5173,
    proxy: { '/api': 'http://localhost:8080' },
  },
})
