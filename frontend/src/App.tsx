import { Suspense } from 'react'
import type { ReactNode } from 'react'
import { BrowserRouter, Navigate, Route, Routes } from 'react-router-dom'
import { AuthProvider, useAuth } from './hooks/useAuth'
import AppLayout from './layouts/AppLayout'
import { ConfirmHost } from './components/confirm'
import ErrorBoundary from './components/ErrorBoundary'
import { lazyPage } from './utils/lazyPage'
import LoginPage from './pages/auth/LoginPage'
import AcceptInvitationPage from './pages/auth/AcceptInvitationPage'
import ForgotPasswordPage from './pages/auth/ForgotPasswordPage'
import ResetPasswordPage from './pages/auth/ResetPasswordPage'
import VerifyEmailPage from './pages/auth/VerifyEmailPage'
import RegisterPage from './pages/auth/RegisterPage'
import PrivacyPage from './pages/PrivacyPage'
import JoinPage from './pages/auth/JoinPage'
import DashboardPage from './pages/dashboard/DashboardPage'
import EmployeeDetailPage from './pages/employees/EmployeeDetailPage'
import EmployeesPage from './pages/employees/EmployeesPage'
import NewEmployeePage from './pages/employees/NewEmployeePage'
import BranchDetailPage from './pages/branches/BranchDetailPage'
import AccountPage from './pages/me/AccountPage'
import MySchedulePage from './pages/me/MySchedulePage'
import SwapsPage from './pages/swaps/SwapsPage'
import HoursPage from './pages/hours/HoursPage'
// Recharts solo se descarga al abrir Estadísticas
const StatisticsPage = lazyPage(() => import('./pages/statistics/StatisticsPage'))
// Panel de soporte de la plataforma: sesión propia, fuera de la app de empresas
const AdminPage = lazyPage(() => import('./pages/admin/AdminPage'))
const AlertsPage = lazyPage(() => import('./pages/alerts/AlertsPage'))
const AbsencesPage = lazyPage(() => import('./pages/absences/AbsencesPage'))
const VacationsPage = lazyPage(() => import('./pages/vacations/VacationsPage'))
import TeamPage from './pages/team/TeamPage'
import BranchesPage from './pages/branches/BranchesPage'
import ScheduleEditorPage from './pages/schedules/ScheduleEditorPage'
import CompanySettingsPage from './pages/settings/CompanySettingsPage'
import SchedulesPage from './pages/schedules/SchedulesPage'
import ShiftTemplatesPage from './pages/templates/ShiftTemplatesPage'
import { manages, type Role } from './types/auth'

function RequireAuth({ children, role }: { children: ReactNode; role?: Role }) {
  const { me, loading } = useAuth()
  if (loading) return <p className="p-6 text-slate-500">Cargando…</p>
  if (!me) return <Navigate to="/login" replace />
  // role="MANAGER": dueño o encargado; role="EMPLOYEE": solo empleados
  if (role && (role === 'MANAGER' ? !manages(me.role) : me.role !== role)) return <Navigate to="/" replace />
  return children
}

function GuestOnly({ children }: { children: ReactNode }) {
  const { me, loading } = useAuth()
  if (loading) return null
  return me ? <Navigate to="/" replace /> : children
}

export default function App() {
  return (
    <ErrorBoundary>
    <AuthProvider>
      <BrowserRouter>
        <Routes>
          <Route path="/login" element={<GuestOnly><LoginPage /></GuestOnly>} />
          <Route path="/register" element={<GuestOnly><RegisterPage /></GuestOnly>} />
          <Route path="/invite/:token" element={<AcceptInvitationPage />} />
          <Route path="/forgot" element={<ForgotPasswordPage />} />
          <Route path="/reset/:token" element={<ResetPasswordPage />} />
          <Route path="/verify/:token" element={<VerifyEmailPage />} />
          <Route path="/join/:code" element={<JoinPage />} />
          <Route path="/privacy" element={<PrivacyPage />} />
          <Route path="/admin/*" element={<Suspense fallback={<p className="p-6 text-slate-500">Cargando…</p>}><AdminPage /></Suspense>} />
          <Route element={<RequireAuth><AppLayout /></RequireAuth>}>
            <Route index element={<DashboardPage />} />
            <Route path="my-schedule" element={<RequireAuth role="EMPLOYEE"><MySchedulePage /></RequireAuth>} />
            <Route path="account" element={<AccountPage />} />
            <Route path="team" element={<TeamPage />} />
            <Route path="swaps" element={<SwapsPage />} />
            <Route path="hours" element={<HoursPage />} />
            <Route path="absences" element={<Suspense fallback={<p className="text-slate-500">Cargando…</p>}><AbsencesPage /></Suspense>} />
            <Route path="vacations" element={<Suspense fallback={<p className="text-slate-500">Cargando…</p>}><VacationsPage /></Suspense>} />
            <Route path="statistics" element={<Suspense fallback={<p className="text-slate-500">Cargando…</p>}><StatisticsPage /></Suspense>} />
            <Route path="employees" element={<RequireAuth role="MANAGER"><EmployeesPage /></RequireAuth>} />
            <Route path="employees/new" element={<RequireAuth role="MANAGER"><NewEmployeePage /></RequireAuth>} />
            <Route path="employees/:id" element={<RequireAuth role="MANAGER"><EmployeeDetailPage /></RequireAuth>} />
            <Route path="branches" element={<RequireAuth role="MANAGER"><BranchesPage /></RequireAuth>} />
            <Route path="branches/:id" element={<RequireAuth role="MANAGER"><BranchDetailPage /></RequireAuth>} />
            <Route path="schedules" element={<RequireAuth role="MANAGER"><SchedulesPage /></RequireAuth>} />
            <Route path="schedules/:id" element={<RequireAuth role="MANAGER"><ScheduleEditorPage /></RequireAuth>} />
            <Route path="settings" element={<RequireAuth role="MANAGER"><CompanySettingsPage /></RequireAuth>} />
            <Route path="templates" element={<RequireAuth role="MANAGER"><ShiftTemplatesPage /></RequireAuth>} />
            <Route path="alerts" element={<RequireAuth role="MANAGER"><Suspense fallback={<p className="text-slate-500">Cargando…</p>}><AlertsPage /></Suspense></RequireAuth>} />
          </Route>
          <Route path="*" element={<Navigate to="/" replace />} />
        </Routes>
        <ConfirmHost />
      </BrowserRouter>
    </AuthProvider>
    </ErrorBoundary>
  )
}
