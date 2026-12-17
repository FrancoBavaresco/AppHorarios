const TOKEN_KEY = 'sm.token'

export const tokenStore = {
  get: () => localStorage.getItem(TOKEN_KEY),
  set: (t: string) => localStorage.setItem(TOKEN_KEY, t),
  clear: () => localStorage.removeItem(TOKEN_KEY),
}

/** Error de API con el detalle RFC 9457 que devuelve el backend. */
export class ApiError extends Error {
  status: number
  fieldErrors: Record<string, string>

  constructor(status: number, message: string, fieldErrors: Record<string, string> = {}) {
    super(message)
    this.status = status
    this.fieldErrors = fieldErrors
  }
}

let onUnauthorized: (() => void) | null = null
export const setUnauthorizedHandler = (fn: () => void) => { onUnauthorized = fn }

async function request(path: string, init: RequestInit = {}): Promise<Response> {
  const headers = new Headers(init.headers)
  if (init.body && !headers.has('Content-Type')) headers.set('Content-Type', 'application/json')
  const token = tokenStore.get()
  if (token) headers.set('Authorization', `Bearer ${token}`)

  const res = await fetch(`/api${path}`, { ...init, headers })
  if (res.status === 401 && token) onUnauthorized?.()
  if (!res.ok) {
    let detail = 'Ocurrió un error inesperado.'
    let errors: Record<string, string> = {}
    try {
      const body = await res.json()
      detail = body.detail ?? detail
      errors = body.errors ?? {}
    } catch { /* respuesta sin cuerpo JSON */ }
    throw new ApiError(res.status, detail, errors)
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
