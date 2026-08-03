import { useState } from 'react'
import { ApiError } from '../api'
import { useAuth } from '../auth'
import { Alert } from '../components'

const DEMO_ACCOUNTS = [
  { label: 'Admin', email: 'admin@example.com' },
  { label: 'Manager', email: 'manager@example.com' },
  { label: 'User', email: 'user@example.com' },
]

export default function LoginPage() {
  const { login, register } = useAuth()
  const [mode, setMode] = useState<'login' | 'register'>('login')
  const [email, setEmail] = useState('')
  const [displayName, setDisplayName] = useState('')
  const [password, setPassword] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})
  const [busy, setBusy] = useState(false)

  async function submit(event: React.FormEvent) {
    event.preventDefault()
    setError(null)
    setFieldErrors({})
    setBusy(true)
    try {
      if (mode === 'login') {
        await login(email, password)
      } else {
        await register(email, displayName, password)
      }
    } catch (err) {
      if (err instanceof ApiError) {
        setError(err.message)
        setFieldErrors(err.fieldErrors ?? {})
      } else {
        setError('Could not reach the API. Is it running on port 8080?')
      }
    } finally {
      setBusy(false)
    }
  }

  function useDemoAccount(demoEmail: string) {
    setMode('login')
    setEmail(demoEmail)
    setPassword('Password123!')
    setError(null)
    setFieldErrors({})
  }

  return (
    <div className="auth-wrap">
      <div className="auth-card">
        <div className="auth-head">
          <div className="brand-mark">SA</div>
          <h1>Secure API Console</h1>
          <p>JWT authentication with role based access control</p>
        </div>

        <div className="tab-row" role="tablist">
          <button role="tab" aria-selected={mode === 'login'} onClick={() => setMode('login')}>
            Sign in
          </button>
          <button role="tab" aria-selected={mode === 'register'} onClick={() => setMode('register')}>
            Create account
          </button>
        </div>

        {error && <Alert kind="error">{error}</Alert>}

        <form onSubmit={submit}>
          <div className="field">
            <label htmlFor="email">Email</label>
            <input
              id="email"
              type="email"
              autoComplete="username"
              required
              value={email}
              onChange={(e) => setEmail(e.target.value)}
            />
            {fieldErrors.email && <div className="field-error">{fieldErrors.email}</div>}
          </div>

          {mode === 'register' && (
            <div className="field">
              <label htmlFor="displayName">Display name</label>
              <input
                id="displayName"
                required
                value={displayName}
                onChange={(e) => setDisplayName(e.target.value)}
              />
              {fieldErrors.displayName && (
                <div className="field-error">{fieldErrors.displayName}</div>
              )}
            </div>
          )}

          <div className="field">
            <label htmlFor="password">Password</label>
            <input
              id="password"
              type="password"
              autoComplete={mode === 'login' ? 'current-password' : 'new-password'}
              required
              value={password}
              onChange={(e) => setPassword(e.target.value)}
            />
            {mode === 'register' && <div className="hint">At least 10 characters.</div>}
            {fieldErrors.password && <div className="field-error">{fieldErrors.password}</div>}
          </div>

          <button className="btn block" type="submit" disabled={busy}>
            {busy ? 'Working...' : mode === 'login' ? 'Sign in' : 'Create account'}
          </button>
        </form>

        <div className="demo-accounts">
          <p>Seeded demo accounts, password Password123!</p>
          <div className="row">
            {DEMO_ACCOUNTS.map((account) => (
              <button key={account.email} onClick={() => useDemoAccount(account.email)}>
                {account.label}
              </button>
            ))}
          </div>
        </div>
      </div>
    </div>
  )
}
