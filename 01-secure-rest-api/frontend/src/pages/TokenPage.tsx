import { useState } from 'react'
import { api } from '../api'
import { useAuth } from '../auth'
import { Alert } from '../components'

interface DecodedJwt {
  header: Record<string, unknown>
  payload: Record<string, unknown>
}

function decode(token: string): DecodedJwt | null {
  const parts = token.split('.')
  if (parts.length !== 3) return null
  try {
    const parse = (segment: string) =>
      JSON.parse(atob(segment.replace(/-/g, '+').replace(/_/g, '/'))) as Record<string, unknown>
    return { header: parse(parts[0]), payload: parse(parts[1]) }
  } catch {
    return null
  }
}

/**
 * Shows what is actually inside the access token and lets you trigger a refresh, so the rotation
 * behaviour is visible rather than just described in the README.
 */
export default function TokenPage() {
  const { accessToken, refresh } = useAuth()
  const [busy, setBusy] = useState(false)
  const [note, setNote] = useState<string | null>(null)

  const decoded = accessToken ? decode(accessToken) : null
  const expiry =
    decoded && typeof decoded.payload.exp === 'number'
      ? new Date(decoded.payload.exp * 1000)
      : null
  const secondsLeft = expiry ? Math.round((expiry.getTime() - Date.now()) / 1000) : null

  async function rotate() {
    setBusy(true)
    setNote(null)
    try {
      await refresh()
      setNote('Got a new access token. The refresh token was rotated too, the old one is revoked.')
    } catch {
      setNote('The refresh token was rejected. Sign in again.')
    } finally {
      setBusy(false)
    }
  }

  return (
    <main className="page">
      <div className="page-head">
        <h1>Token inspector</h1>
        <p>
          The access token is a signed JWT. The API verifies the signature, issuer and expiry on
          every request, and never looks the session up in a database.
        </p>
      </div>

      {note && <Alert kind="info">{note}</Alert>}

      <div className="stat-row">
        <div className="stat">
          <div className="stat-label">Expires in</div>
          <div className="stat-value">{secondsLeft === null ? '-' : `${secondsLeft}s`}</div>
        </div>
        <div className="stat">
          <div className="stat-label">Algorithm</div>
          <div className="stat-value" style={{ fontSize: '1.2rem' }}>
            {String(decoded?.header.alg ?? '-')}
          </div>
        </div>
        <div className="stat">
          <div className="stat-label">API base</div>
          <div className="stat-value" style={{ fontSize: '0.95rem', wordBreak: 'break-all' }}>
            {api.baseUrl}
          </div>
        </div>
      </div>

      <div className="grid-2">
        <div className="card">
          <h2 className="card-title">Raw access token</h2>
          <div className="token-box">{accessToken}</div>
          <button className="btn" style={{ marginTop: '1rem' }} onClick={rotate} disabled={busy}>
            {busy ? 'Refreshing...' : 'Refresh the token pair'}
          </button>
        </div>

        <div className="card">
          <h2 className="card-title">Decoded claims</h2>
          <div className="token-box" style={{ maxHeight: '240px' }}>
            <pre style={{ margin: 0, whiteSpace: 'pre-wrap' }}>
              {JSON.stringify(decoded?.payload ?? {}, null, 2)}
            </pre>
          </div>
        </div>
      </div>
    </main>
  )
}
