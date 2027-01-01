import type { ReactNode } from 'react'
import { Link } from 'react-router-dom'
import { usePageTitle } from '../hooks/usePageTitle'

export default function AuthLayout({ title, children }: { title: string; children: ReactNode }) {
  usePageTitle(title)
  return (
    <main className="flex min-h-svh items-center justify-center px-4 py-10">
      <div className="w-full max-w-md">
        <p className="mb-2 text-center text-sm font-semibold tracking-wide text-indigo-600">SHIFT MANAGER</p>
        <h1 className="mb-6 text-center text-2xl font-bold">{title}</h1>
        <div className="rounded-xl border border-slate-200 bg-surface p-6 shadow-sm">{children}</div>
        <p className="mt-4 text-center text-sm"><Link to="/privacy" className="link">Privacidad: qué datos se guardan</Link></p>
      </div>
    </main>
  )
}
