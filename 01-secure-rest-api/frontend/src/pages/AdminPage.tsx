import { useCallback, useEffect, useState } from 'react'
import { ApiError, api, type Role, type User } from '../api'
import { useAuth } from '../auth'
import { Alert, RoleBadge, initials } from '../components'

const ALL_ROLES: Role[] = ['USER', 'MANAGER', 'ADMIN']

export default function AdminPage() {
  const { accessToken } = useAuth()
  const [users, setUsers] = useState<User[]>([])
  const [stats, setStats] = useState<Record<string, number>>({})
  const [error, setError] = useState<string | null>(null)
  const [loading, setLoading] = useState(true)

  const load = useCallback(async () => {
    if (!accessToken) return
    setLoading(true)
    setError(null)
    try {
      const [userList, roleStats] = await Promise.all([
        api.listUsers(accessToken),
        api.stats(accessToken),
      ])
      setUsers(userList)
      setStats(roleStats)
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not load the admin data')
    } finally {
      setLoading(false)
    }
  }, [accessToken])

  useEffect(() => {
    void load()
  }, [load])

  async function toggleRole(user: User, role: Role) {
    if (!accessToken) return
    const next = user.roles.includes(role)
      ? user.roles.filter((r) => r !== role)
      : [...user.roles, role]
    try {
      await api.setRoles(accessToken, user.id, next)
      await load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not update the roles')
    }
  }

  return (
    <main className="page">
      <div className="page-head">
        <h1>Administration</h1>
        <p>
          Everything on this page sits behind <code>hasRole('ADMIN')</code>. A manager or user token
          gets a 403 from the same endpoints.
        </p>
      </div>

      {error && <Alert kind="error">{error}</Alert>}

      <div className="stat-row">
        <div className="stat">
          <div className="stat-label">Accounts</div>
          <div className="stat-value">{users.length}</div>
        </div>
        {ALL_ROLES.map((role) => (
          <div className="stat" key={role}>
            <div className="stat-label">{role.toLowerCase()}s</div>
            <div className="stat-value">{stats[role] ?? 0}</div>
          </div>
        ))}
      </div>

      <div className="card">
        <h2 className="card-title">Accounts and roles</h2>
        {loading ? (
          <div className="empty">Loading...</div>
        ) : (
          <div className="table-scroll">
            <table>
              <thead>
                <tr>
                  <th>Account</th>
                  <th>Roles</th>
                  <th>Grant or revoke</th>
                </tr>
              </thead>
              <tbody>
                {users.map((user) => (
                  <tr key={user.id}>
                    <td>
                      <div style={{ display: 'flex', alignItems: 'center', gap: '0.6rem' }}>
                        <div className="avatar">{initials(user.displayName)}</div>
                        <div>
                          <div style={{ fontWeight: 550 }}>{user.displayName}</div>
                          <div style={{ fontSize: '0.78rem', color: 'var(--text-muted)' }}>
                            {user.email}
                          </div>
                        </div>
                      </div>
                    </td>
                    <td>
                      <span className="badge-list">
                        {user.roles.length === 0 ? (
                          <span className="badge">none</span>
                        ) : (
                          user.roles.map((role) => <RoleBadge key={role} role={role} />)
                        )}
                      </span>
                    </td>
                    <td>
                      <div style={{ display: 'flex', gap: '0.3rem', flexWrap: 'wrap' }}>
                        {ALL_ROLES.map((role) => (
                          <button
                            key={role}
                            className="btn secondary"
                            style={{ padding: '0.3rem 0.6rem', fontSize: '0.78rem' }}
                            onClick={() => toggleRole(user, role)}
                          >
                            {user.roles.includes(role) ? `- ${role}` : `+ ${role}`}
                          </button>
                        ))}
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>
    </main>
  )
}
