import { useState } from 'react'
import { beginLogin, config } from '../oauth'

export default function LandingPage() {
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  async function signIn() {
    setBusy(true)
    setError(null)
    try {
      await beginLogin()
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not start the sign in flow')
      setBusy(false)
    }
  }

  return (
    <div className="auth-wrap">
      <div className="hero">
        <div className="brand-mark" style={{ width: 44, height: 44, margin: '0 auto 1.2rem', fontSize: '1rem' }}>
          OIDC
        </div>
        <h1>OAuth2 and OpenID Connect</h1>
        <p>
          A public client signing in with the authorization code flow and PKCE, then calling a resource
          server that trusts nothing but the token signature.
        </p>

        {error && (
          <div className="alert error" role="alert">
            {error}
          </div>
        )}

        <button className="btn" onClick={signIn} disabled={busy} style={{ padding: '0.7rem 1.6rem' }}>
          {busy ? 'Redirecting...' : 'Sign in with the identity provider'}
        </button>

        <div className="card" style={{ marginTop: '2.5rem', textAlign: 'left' }}>
          <h2 className="card-title">What happens when you click</h2>
          <ol className="flow-steps">
            <li>
              <strong>A verifier is generated here</strong>
              A random secret is created in this browser and kept in session storage. Only its SHA-256
              hash is sent to the provider.
            </li>
            <li>
              <strong>You are redirected to the provider</strong>
              You authenticate there, not here. This app never sees your password.
            </li>
            <li>
              <strong>You approve the scopes</strong>
              The consent screen decides what the token is allowed to do. Untick one and watch the API
              start refusing that call.
            </li>
            <li>
              <strong>The code comes back and is exchanged</strong>
              The code is worthless on its own. It is only redeemable together with the original
              verifier, which never left this browser.
            </li>
          </ol>

          <dl className="kv" style={{ marginTop: '1.5rem' }}>
            <dt>Provider</dt>
            <dd>{config.issuer}</dd>
            <dt>Client id</dt>
            <dd>{config.clientId}</dd>
            <dt>Redirect</dt>
            <dd>{config.redirectUri}</dd>
            <dt>API</dt>
            <dd>{config.apiBaseUrl}</dd>
          </dl>
        </div>

        <div className="footer-note">
          Demo users <code>alice</code> and <code>bob</code>, password <code>Password123!</code>
        </div>
      </div>
    </div>
  )
}
