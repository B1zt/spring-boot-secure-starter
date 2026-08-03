import { useCallback, useState } from 'react'
import { Navigate, Route, Routes } from 'react-router-dom'
import CallbackPage from './pages/CallbackPage'
import DashboardPage from './pages/DashboardPage'
import LandingPage from './pages/LandingPage'
import { config, decodeJwt, logout, readTokens, type TokenSet } from './oauth'

function initials(name: string): string {
  return name.slice(0, 2).toUpperCase()
}

export default function App() {
  const [tokens, setTokens] = useState<TokenSet | null>(() => readTokens())

  const onSignedIn = useCallback((next: TokenSet) => setTokens(next), [])

  const claims = tokens?.idToken ? decodeJwt(tokens.idToken)?.payload : undefined
  const username = String(claims?.sub ?? 'user')

  return (
    <Routes>
      <Route path="/callback" element={<CallbackPage onSignedIn={onSignedIn} />} />
      <Route
        path="/"
        element={
          tokens ? (
            <div className="app-shell">
              <header className="topbar">
                <div className="brand">
                  <div className="brand-mark">ID</div>
                  OAuth2 Demo Client
                </div>
                <nav className="nav">
                  <a href={`${config.issuer}/.well-known/openid-configuration`} target="_blank" rel="noreferrer">
                    Discovery
                  </a>
                  <a href={`${config.apiBaseUrl}/swagger-ui.html`} target="_blank" rel="noreferrer">
                    API docs
                  </a>
                  <div className="who">
                    <div className="avatar">{initials(username)}</div>
                    <div>
                      <div className="who-name">{username}</div>
                      <div className="who-email">{config.clientId}</div>
                    </div>
                    <button
                      className="btn secondary"
                      onClick={() => {
                        const idToken = tokens.idToken
                        setTokens(null)
                        void logout(idToken)
                      }}
                    >
                      Sign out
                    </button>
                  </div>
                </nav>
              </header>
              <DashboardPage tokens={tokens} />
              <div className="footer-note">
                Spring Authorization Server &middot; Spring Security resource server &middot; PKCE
                &middot; provider at <code>{config.issuer}</code>
              </div>
            </div>
          ) : (
            <LandingPage />
          )
        }
      />
      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  )
}
