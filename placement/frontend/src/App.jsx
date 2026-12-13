import { BrowserRouter, Navigate, Outlet, Route, Routes, useLocation } from 'react-router-dom'
import { AuthProvider } from './context/AuthContext'
import { useAuth } from './context/useAuth'
import { ToastProvider } from './context/ToastContext'
import AppShell from './components/AppShell'
import AuthPage from './pages/AuthPage'
import { AdminDashboard, StudentDashboard } from './pages/Dashboards'
import ProfilePage from './pages/ProfilePage'
import DrivesPage from './pages/DrivesPage'
import ApplicationsPage from './pages/ApplicationsPage'
import AssistantPage from './pages/AssistantPage'
import AdminStudentsPage from './pages/AdminStudentsPage'
import AdminCompaniesPage from './pages/AdminCompaniesPage'
import AdminDrivesPage from './pages/AdminDrivesPage'
import AdminDocumentsPage from './pages/AdminDocumentsPage'

function RequireRole({ role }) {
  const { session, user } = useAuth()
  const location = useLocation()
  if (!session) return <Navigate to="/login" replace state={{ from: location }} />
  if (user?.role !== role) return <Navigate to={user?.role === 'ADMIN' ? '/admin' : '/student'} replace />
  return <Outlet />
}

function HomeRedirect() {
  const { user } = useAuth()
  return <Navigate to={user?.role === 'ADMIN' ? '/admin' : user ? '/student' : '/login'} replace />
}

function RouteTable() {
  return (
    <Routes>
      <Route path="/" element={<HomeRedirect />} />
      <Route path="/login" element={<AuthPage key="login" mode="login" />} />
      <Route path="/register" element={<AuthPage key="register" mode="register" />} />
      <Route element={<RequireRole role="STUDENT" />}>
        <Route path="/student" element={<AppShell />}>
          <Route index element={<StudentDashboard />} />
          <Route path="profile" element={<ProfilePage />} />
          <Route path="drives" element={<DrivesPage />} />
          <Route path="applications" element={<ApplicationsPage />} />
          <Route path="assistant" element={<AssistantPage />} />
        </Route>
      </Route>
      <Route element={<RequireRole role="ADMIN" />}>
        <Route path="/admin" element={<AppShell />}>
          <Route index element={<AdminDashboard />} />
          <Route path="students" element={<AdminStudentsPage />} />
          <Route path="companies" element={<AdminCompaniesPage />} />
          <Route path="drives" element={<AdminDrivesPage />} />
          <Route path="applications" element={<ApplicationsPage />} />
          <Route path="documents" element={<AdminDocumentsPage />} />
        </Route>
      </Route>
      <Route path="*" element={<HomeRedirect />} />
    </Routes>
  )
}

export default function App() {
  return (
    <BrowserRouter>
      <AuthProvider>
        <ToastProvider>
          <RouteTable />
        </ToastProvider>
      </AuthProvider>
    </BrowserRouter>
  )
}
