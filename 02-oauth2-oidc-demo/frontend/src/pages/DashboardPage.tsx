import { useCallback, useEffect, useState } from 'react'
import { ApiError, api, type Message, type TokenView } from '../api'
import { beginLogin, config, decodeJwt, type TokenSet } from '../oauth'

const ALL_SCOPES = ['openid', 'profile', 'email', 'messages.read', 'messages.write']

export default function DashboardPage({ tokens }: { tokens: TokenSet }) {
  const [profile, setProfile] = useState<TokenView | null>(null)
  const [messages, setMessages] = useState<Message[]>([])
  const [draft, setDraft] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [notice, setNotice] = useState<string | null>(null)
  const [secondsLeft, setSecondsLeft] = useState(0)

  const idClaims = tokens.idToken ? decodeJwt(tokens.idToken)?.payload : undefined
  const accessClaims = decodeJwt(tokens.accessToken)?.payload
  const grantedScopes = (tokens.scope ?? String(accessClaims?.scope ?? '')).split(' ').filter(Boolean)

  useEffect(() => {
    const tick = () => setSecondsLeft(Math.max(0, Math.round((tokens.expiresAt - Date.now()) / 1000)))
    tick()
    const timer = setInterval(tick, 1000)
    return () => clearInterval(timer)
  }, [tokens.expiresAt])

  const load = useCallback(async () => {
    setError(null)
    try {
      setProfile(await api.profile(tokens.accessToken))
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not read the profile')
      return
    }
    try {
      setMessages(await api.listMessages(tokens.accessToken))
    } catch (err) {
      // Not fatal: it just means messages.read was not granted.
      setMessages([])
      setError(err instanceof ApiError ? err.message : 'Could not load the messages')
    }
  }, [tokens.accessToken])

  useEffect(() => {
    void load()
  }, [load])

  async function post(event: React.FormEvent) {
    event.preventDefault()
    if (!draft.trim()) return
    setError(null)
    setNotice(null)
    try {
      await api.postMessage(tokens.accessToken, draft.trim())
      setDraft('')
      await load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not post the message')
    }
  }

  async function remove(id: number) {
    setError(null)
    try {
      await api.deleteMessage(tokens.accessToken, id)
      await load()
    } catch (err) {
      setError(
        err instanceof ApiError && err.status === 403
          ? 'Deleting needs the messages.write scope and the ADMIN role. Sign in as bob.'
          : 'Could not delete the message',
      )
    }
  }

  return (
    <main className="page">
      <div className="page-head">
        <h1>Signed in</h1>
        <p>
          Everything here came from a token this app exchanged itself. The resource server at{' '}
          <code>{config.apiBaseUrl}</code> verified it against the provider's public keys.
        </p>
      </div>

      {error && (
        <div className="alert error" role="alert">
          {error}
        </div>
      )}
      {notice && <div className="alert info">{notice}</div>}

      <div className="stat-row">
        <div className="stat">
          <div className="stat-label">Access token expires in</div>
          <div className="stat-value">{secondsLeft}s</div>
        </div>
        <div className="stat">
          <div className="stat-label">Subject</div>
          <div className="stat-value" style={{ fontSize: '1.15rem' }}>
            {profile?.subject ?? String(idClaims?.sub ?? '-')}
          </div>
        </div>
        <div className="stat">
          <div className="stat-label">Roles</div>
          <div className="stat-value" style={{ fontSize: '1.15rem' }}>
            {profile?.roles.join(', ') || 'none'}
          </div>
        </div>
        <div className="stat">
          <div className="stat-label">Refresh token</div>
          <div className="stat-value" style={{ fontSize: '1.05rem' }}>
            {tokens.refreshToken ? 'issued' : 'not issued'}
          </div>
        </div>
      </div>

      <div className="card">
        <h2 className="card-title">Granted scopes</h2>
        <div className="scope-chips">
          {ALL_SCOPES.map((scope) => (
            <span key={scope} className={`chip ${grantedScopes.includes(scope) ? '' : 'absent'}`}>
              {scope}
            </span>
          ))}
        </div>
        <p style={{ fontSize: '0.84rem', color: 'var(--text-muted)', marginBottom: 0, marginTop: '1rem' }}>
          Struck through scopes were requested but not approved. The resource server enforces the
          difference, not this app.
        </p>
      </div>

      <div className="card">
        <h2 className="card-title">Renewing without a password</h2>
        <p style={{ fontSize: '0.87rem', color: 'var(--text-muted)', marginTop: 0 }}>
          This is a public client, so the provider will not hand it a refresh token: a browser cannot
          keep one secret. Instead it asks for a new code with <code>prompt=none</code>, which succeeds
          only while the session at the provider is still alive and never shows a login form.
        </p>
        <div className="button-row">
          <button
            className="btn"
            onClick={() => {
              setNotice('Asking the provider for a new token with prompt=none...')
              void beginLogin({ silent: true })
            }}
          >
            Renew silently
          </button>
          <button className="btn secondary" onClick={() => void load()}>
            Re-read the API
          </button>
        </div>
      </div>

      <div className="grid-2">
        <div className="card">
          <h2 className="card-title">ID token claims</h2>
          <div className="token-box" style={{ maxHeight: '220px' }}>
            <pre style={{ margin: 0, whiteSpace: 'pre-wrap' }}>
              {JSON.stringify(idClaims ?? { note: 'no id token' }, null, 2)}
            </pre>
          </div>
          <p style={{ fontSize: '0.8rem', color: 'var(--text-muted)', marginBottom: 0 }}>
            The ID token says who you are. It is for this app to read.
          </p>
        </div>

        <div className="card">
          <h2 className="card-title">Access token claims</h2>
          <div className="token-box" style={{ maxHeight: '220px' }}>
            <pre style={{ margin: 0, whiteSpace: 'pre-wrap' }}>
              {JSON.stringify(accessClaims ?? {}, null, 2)}
            </pre>
          </div>
          <p style={{ fontSize: '0.8rem', color: 'var(--text-muted)', marginBottom: 0 }}>
            The access token says what you may do. It is for the API to verify.
          </p>
        </div>
      </div>

      <div className="card">
        <h2 className="card-title">Protected resource</h2>
        <form onSubmit={post} className="inline-form" style={{ marginBottom: '1.25rem' }}>
          <input
            value={draft}
            maxLength={500}
            placeholder="Post a message, needs the messages.write scope"
            onChange={(e) => setDraft(e.target.value)}
          />
          <button className="btn" type="submit" disabled={!draft.trim()}>
            Post
          </button>
        </form>

        {messages.length === 0 ? (
          <div className="empty">Nothing to show. The messages.read scope may not have been granted.</div>
        ) : (
          <ul className="message-list">
            {messages.map((message) => (
              <li key={message.id}>
                <div style={{ display: 'flex', gap: '1rem', alignItems: 'flex-start' }}>
                  <div style={{ flex: 1 }}>
                    {message.text}
                    <div className="message-author">
                      #{message.id} &middot; {message.author} &middot;{' '}
                      {new Date(message.createdAt).toLocaleString()}
                    </div>
                  </div>
                  <button className="btn danger" onClick={() => remove(message.id)}>
                    Delete
                  </button>
                </div>
              </li>
            ))}
          </ul>
        )}
      </div>
    </main>
  )
}
