import type { ReactNode } from 'react'
import { BrowserRouter, Navigate, Route, Routes } from 'react-router-dom'
import { AuthProvider, useAuth } from './hooks/useAuth'
import AppLayout from './layouts/AppLayout'
import LoginPage from './pages/auth/LoginPage'
import AcceptInvitationPage from './pages/auth/AcceptInvitationPage'
import RegisterPage from './pages/auth/RegisterPage'
import DashboardPage from './pages/dashboard/DashboardPage'
import EmployeeDetailPage from './pages/employees/EmployeeDetailPage'
import EmployeesPage from './pages/employees/EmployeesPage'
import NewEmployeePage from './pages/employees/NewEmployeePage'
import ScheduleEditorPage from './pages/schedules/ScheduleEditorPage'
import SchedulesPage from './pages/schedules/SchedulesPage'
import CompanySettingsPage from './pages/settings/CompanySettingsPage'
import type { Role } from './types/auth'

function RequireAuth({ children, role }: { children: ReactNode; role?: Role }) {
  const { me, loading } = useAuth()
  if (loading) return <p className="p-6 text-slate-500">Cargando…</p>
  if (!me) return <Navigate to="/login" replace />
  if (role && me.role !== role) return <Navigate to="/" replace />
  return children
}

function GuestOnly({ children }: { children: ReactNode }) {
  const { me, loading } = useAuth()
  if (loading) return null
  return me ? <Navigate to="/" replace /> : children
}

export default function App() {
  return (
    <AuthProvider>
      <BrowserRouter>
        <Routes>
          <Route path="/login" element={<GuestOnly><LoginPage /></GuestOnly>} />
          <Route path="/register" element={<GuestOnly><RegisterPage /></GuestOnly>} />
          <Route path="/invite/:token" element={<GuestOnly><AcceptInvitationPage /></GuestOnly>} />
          <Route element={<RequireAuth><AppLayout /></RequireAuth>}>
            <Route index element={<DashboardPage />} />
            <Route path="employees" element={<RequireAuth role="MANAGER"><EmployeesPage /></RequireAuth>} />
            <Route path="employees/new" element={<RequireAuth role="MANAGER"><NewEmployeePage /></RequireAuth>} />
            <Route path="employees/:id" element={<RequireAuth role="MANAGER"><EmployeeDetailPage /></RequireAuth>} />
            <Route path="schedules" element={<RequireAuth role="MANAGER"><SchedulesPage /></RequireAuth>} />
            <Route path="schedules/:id" element={<RequireAuth role="MANAGER"><ScheduleEditorPage /></RequireAuth>} />
            <Route path="settings" element={<RequireAuth role="MANAGER"><CompanySettingsPage /></RequireAuth>} />
          </Route>
          <Route path="*" element={<Navigate to="/" replace />} />
        </Routes>
      </BrowserRouter>
    </AuthProvider>
  )
}
