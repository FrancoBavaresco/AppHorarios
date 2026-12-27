import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from 'react'
import { Alert, Button } from '../components/ui'
import { api, ApiError, setUnauthorizedHandler, shouldRenew, tokenStore } from '../services/api'
import type { Me, TokenResponse } from '../types/auth'

interface RegisterInput {
  companyName: string
  timeZone: string
  firstName: string
  lastName: string
  email: string
  password: string
}

interface AuthState {
  me: Me | null
  loading: boolean
  /** `remember`: mantener la sesión iniciada (se renueva con el uso). */
  login: (email: string, password: string, remember: boolean) => Promise<void>
  /** Entrar con el ID token de «Continuar con Google» (con contraseña solo si el servidor la pidió). */
  loginWithGoogle: (credential: string, remember: boolean, password?: string) => Promise<void>
  registerWithGoogle: (credential: string, companyName: string, timeZone: string, password?: string) => Promise<void>
  register: (input: RegisterInput) => Promise<void>
  switchCompany: (companyId: number) => Promise<void>
  /** Adopta una sesión emitida por otro flujo (p. ej. aceptar invitación). */
  adopt: (r: TokenResponse) => void
  /** Refleja en la app el nombre que la persona acaba de guardar en «Mi cuenta». */
  rename: (firstName: string, lastName: string) => void
  logout: () => void
}

const AuthContext = createContext<AuthState | null>(null)

export function AuthProvider({ children }: { children: ReactNode }) {
  const [me, setMe] = useState<Me | null>(null)
  const [loading, setLoading] = useState(true)
  /** Hay sesión guardada pero el servidor no contestó: no se cierra, se ofrece reintentar. */
  const [offline, setOffline] = useState(false)

  const logout = useCallback(() => {
    tokenStore.clear()
    setMe(null)
  }, [])

  const accept = useCallback((r: TokenResponse) => {
    tokenStore.set(r.accessToken)
    setMe(r.me)
  }, [])

  const restore = useCallback(() => {
    if (!tokenStore.get()) {
      setLoading(false)
      return
    }
    setLoading(true)
    api<Me>('/me').then((m) => { setMe(m); setOffline(false) })
      .catch((err) => {
        if (err instanceof ApiError && (err.status === 401 || err.status === 403)) { logout(); setOffline(false) }
        else setOffline(true)
      })
      .finally(() => setLoading(false))
  }, [logout])

  useEffect(() => {
    setUnauthorizedHandler(logout)
    restore()
  }, [logout, restore])

  // Sesión que se mantiene: se renueva una vez por día, al abrir la app o al volver a ella
  const signedIn = me !== null
  useEffect(() => {
    if (!signedIn) return
    const renew = () => {
      const old = tokenStore.get()
      if (document.visibilityState !== 'visible' || !old || !shouldRenew(old)) return
      api<TokenResponse>('/auth/refresh', { method: 'POST' })
        // si mientras tanto salió o cambió de empresa, vale lo último que hizo
        .then((r) => { if (tokenStore.get() === old) tokenStore.set(r.accessToken) })
        .catch(() => {}) // se reintenta la próxima vez; la sesión actual sigue
    }
    renew()
    document.addEventListener('visibilitychange', renew)
    return () => document.removeEventListener('visibilitychange', renew)
  }, [signedIn])

  // Al volver la conexión se reintenta solo
  useEffect(() => {
    if (!offline) return
    window.addEventListener('online', restore)
    return () => window.removeEventListener('online', restore)
  }, [offline, restore])

  const value = useMemo<AuthState>(() => ({
    me,
    loading,
    logout,
    adopt: accept,
    rename: (firstName, lastName) => setMe((m) => m && { ...m, firstName, lastName }),
    login: async (email, password, remember) =>
      accept(await api<TokenResponse>('/auth/login', { method: 'POST', body: JSON.stringify({ email, password, remember }) })),
    loginWithGoogle: async (credential, remember, password) =>
      accept(await api<TokenResponse>('/auth/google', { method: 'POST', body: JSON.stringify({ credential, password, remember }) })),
    registerWithGoogle: async (credential, companyName, timeZone, password) =>
      accept(await api<TokenResponse>('/auth/register/google', { method: 'POST', body: JSON.stringify({ credential, companyName, timeZone, password }) })),
    register: async (input) =>
      accept(await api<TokenResponse>('/auth/register', { method: 'POST', body: JSON.stringify(input) })),
    switchCompany: async (companyId) =>
      accept(await api<TokenResponse>(`/auth/switch-company/${companyId}`, { method: 'POST' })),
  }), [me, loading, logout, accept])

  if (offline) {
    return (
      <main className="mx-auto max-w-md space-y-4 px-4 py-16">
        <Alert>No se pudo conectar con el servidor. Tu sesión sigue abierta.</Alert>
        <Button onClick={restore} disabled={loading} className="w-full">{loading ? 'Conectando…' : 'Reintentar'}</Button>
      </main>
    )
  }
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}

// eslint-disable-next-line react-refresh/only-export-components
export function useAuth() {
  const ctx = useContext(AuthContext)
  if (!ctx) throw new Error('useAuth debe usarse dentro de AuthProvider')
  return ctx
}
