import { NavLink, Navigate, Route, Routes } from 'react-router-dom'
import { api } from './api'
import { useAuth } from './auth'
import { RoleBadge, initials } from './components'
import AdminPage from './pages/AdminPage'
import LoginPage from './pages/LoginPage'
import TasksPage from './pages/TasksPage'
import TokenPage from './pages/TokenPage'

function TopBar() {
  const { user, logout, hasRole } = useAuth()
  if (!user) return null

  return (
    <header className="topbar">
      <div className="brand">
        <div className="brand-mark">SA</div>
        Secure API Console
      </div>

      <nav className="nav">
        <NavLink to="/tasks">Tasks</NavLink>
        <NavLink to="/token">Token</NavLink>
        {hasRole('ADMIN') && <NavLink to="/admin">Admin</NavLink>}
        <a href={`${api.baseUrl}/swagger-ui.html`} target="_blank" rel="noreferrer">
          Swagger
        </a>

        <div className="who">
          <div className="avatar">{initials(user.displayName)}</div>
          <div>
            <div className="who-name">{user.displayName}</div>
            <div className="who-email">{user.email}</div>
          </div>
          <span className="badge-list">
            {user.roles.map((role) => (
              <RoleBadge key={role} role={role} />
            ))}
          </span>
          <button className="btn secondary" onClick={() => void logout()}>
            Sign out
          </button>
        </div>
      </nav>
    </header>
  )
}

export default function App() {
  const { user, ready, hasRole } = useAuth()

  if (!ready) {
    return <div className="empty" style={{ paddingTop: '25vh' }}>Restoring your session...</div>
  }

  if (!user) {
    return <LoginPage />
  }

  return (
    <div className="app-shell">
      <TopBar />
      <Routes>
        <Route path="/tasks" element={<TasksPage />} />
        <Route path="/token" element={<TokenPage />} />
        <Route
          path="/admin"
          element={hasRole('ADMIN') ? <AdminPage /> : <Navigate to="/tasks" replace />}
        />
        <Route path="*" element={<Navigate to="/tasks" replace />} />
      </Routes>
      <div className="footer-note">
        Spring Boot 3 &middot; Spring Security &middot; PostgreSQL &middot; JWT &middot; API at{' '}
        <code>{api.baseUrl}</code>
      </div>
    </div>
  )
}
