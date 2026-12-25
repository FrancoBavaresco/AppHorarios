import { Component, type ReactNode } from 'react'
import { Button } from './ui'

/** Si una pantalla falla, muestra un aviso con salida en lugar de dejar toda la app en blanco. */
export default class ErrorBoundary extends Component<{ children: ReactNode }, { failed: boolean }> {
  state = { failed: false }

  static getDerivedStateFromError() {
    return { failed: true }
  }

  render() {
    if (!this.state.failed) return this.props.children
    return (
      <div role="alert" className="mx-auto max-w-md space-y-3 p-6 text-center">
        <h1 className="text-lg font-semibold">No se pudo abrir esta pantalla</h1>
        <p className="text-sm text-slate-600">Puede ser la conexión o una actualización reciente de la app. Actualizá la página para volver a intentar.</p>
        <Button type="button" onClick={() => window.location.reload()}>Actualizar</Button>
      </div>
    )
  }
}
