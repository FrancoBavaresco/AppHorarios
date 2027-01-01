const TOKEN_KEY = 'sm.token'

export const tokenStore = {
  get: () => localStorage.getItem(TOKEN_KEY),
  set: (t: string) => localStorage.setItem(TOKEN_KEY, t),
  clear: () => localStorage.removeItem(TOKEN_KEY),
}

const RENEW_AFTER = 24 * 60 * 60 // segundos

/** La sesión guardada es de las que se mantienen y tiene más de un día: conviene renovarla. */
export function shouldRenew(token: string): boolean {
  try {
    const p = JSON.parse(atob(token.split('.')[1].replace(/-/g, '+').replace(/_/g, '/')))
    return p.rem === true && Date.now() / 1000 - p.iat > RENEW_AFTER
  } catch {
    return false
  }
}

/** CREATE: la cuenta no tiene contraseña y hay que elegirla. CONFIRM: ya tiene, se escribe para vincular Google. */
export interface PasswordNeed { step: 'CREATE' | 'CONFIRM'; email: string }

/** Error de API con el detalle RFC 9457 que devuelve el backend. */
export class ApiError extends Error {
  status: number
  fieldErrors: Record<string, string>
  /** Google identificó a la persona pero falta su contraseña (428). */
  passwordNeed: PasswordNeed | null
  /** Motivo de un 409 al que la pantalla le ofrece una salida (p. ej. ON_VACATION). */
  code: string | null

  constructor(status: number, message: string, fieldErrors: Record<string, string> = {}, passwordNeed: PasswordNeed | null = null, code: string | null = null) {
    super(message)
    this.status = status
    this.fieldErrors = fieldErrors
    this.passwordNeed = passwordNeed
    this.code = code
  }
}

let onUnauthorized: (() => void) | null = null
export const setUnauthorizedHandler = (fn: () => void) => { onUnauthorized = fn }

/** Rutas que no usan la sesión: un 401 ahí es una contraseña errónea, no una sesión vencida. */
const PUBLIC_PATH = /^\/(auth\/(?!switch-company|refresh)|invitations\/|join\/)/

async function request(path: string, init: RequestInit = {}): Promise<Response> {
  const headers = new Headers(init.headers)
  if (init.body && !headers.has('Content-Type')) headers.set('Content-Type', 'application/json')
  const token = PUBLIC_PATH.test(path) ? null : tokenStore.get()
  if (token) headers.set('Authorization', `Bearer ${token}`)

  const res = await fetch(`/api${path}`, { ...init, headers })
  if (res.status === 401 && token) onUnauthorized?.()
  if (!res.ok) {
    let detail = res.status === 413 ? 'El archivo es demasiado grande.' : 'Ocurrió un error inesperado.'
    let errors: Record<string, string> = {}
    let need: PasswordNeed | null = null
    let code: string | null = null
    try {
      const body = await res.json()
      detail = body.detail ?? detail
      errors = body.errors ?? {}
      code = body.code ?? null
      if (body.passwordStep) need = { step: body.passwordStep, email: body.email }
    } catch { /* respuesta sin cuerpo JSON */ }
    throw new ApiError(res.status, detail, errors, need, code)
  }
  return res
}

export async function api<T>(path: string, init: RequestInit = {}): Promise<T> {
  const res = await request(path, init)
  return res.status === 204 ? (undefined as T) : res.json()
}

/** Descarga un archivo autenticado usando el nombre que indica el servidor. */
export async function download(path: string): Promise<void> {
  const res = await request(path)
  const disposition = res.headers.get('Content-Disposition') ?? ''
  const name = /filename="?([^";]+)"?/.exec(disposition)?.[1] ?? 'descarga'
  const url = URL.createObjectURL(await res.blob())
  const a = document.createElement('a')
  a.href = url
  a.download = name
  a.click()
  setTimeout(() => URL.revokeObjectURL(url), 1000)
}
