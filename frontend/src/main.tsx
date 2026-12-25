import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import './index.css'
import App from './App.tsx'
import { watchInstall } from './utils/install'
import { applyTheme } from './utils/theme'

applyTheme() // antes de pintar, para no mostrar un destello claro en modo oscuro
watchInstall()

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <App />
  </StrictMode>,
)
