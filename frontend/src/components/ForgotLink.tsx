import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { authConfig } from '../services/authConfig'

/** «Olvidé mi contraseña»; sin correo configurado en el servidor no se muestra (o se muestra `fallback`). */
export default function ForgotLink({ fallback = null }: { fallback?: string | null }) {
  const [enabled, setEnabled] = useState<boolean | null>(null)
  useEffect(() => { authConfig().then((c) => setEnabled(c.passwordReset)) }, [])
  if (enabled == null) return null
  if (!enabled) return fallback ? <p className="text-sm text-slate-600">{fallback}</p> : null
  return <Link to="/forgot" className="block text-center text-sm font-medium text-indigo-600 hover:underline">Olvidé mi contraseña</Link>
}
