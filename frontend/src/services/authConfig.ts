import { api } from './api'

export interface AuthConfig {
  /** null = «Continuar con Google» apagado. */
  googleClientId: string | null
  /** El servidor puede mandar por correo el enlace de «Olvidé mi contraseña». */
  passwordReset: boolean
  /** Correo para consultas de privacidad, si el servidor lo tiene configurado. */
  privacyContact: string | null
}

let promise: Promise<AuthConfig> | null = null

/** Configuración pública del ingreso (se pide una sola vez). */
export function authConfig(): Promise<AuthConfig> {
  promise ??= api<AuthConfig>('/auth/config').catch(() => { promise = null; return { googleClientId: null, passwordReset: false, privacyContact: null } })
  return promise
}
