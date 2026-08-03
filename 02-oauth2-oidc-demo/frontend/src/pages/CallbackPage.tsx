import { useEffect, useRef, useState } from 'react'
import { useNavigate, useSearchParams } from 'react-router-dom'
import { completeLogin, type TokenSet } from '../oauth'

export default function CallbackPage({ onSignedIn }: { onSignedIn: (tokens: TokenSet) => void }) {
  const [searchParams] = useSearchParams()
  const navigate = useNavigate()
  const [error, setError] = useState<string | null>(null)
  // StrictMode runs effects twice in development; the code may only be exchanged once.
  const exchanged = useRef(false)

  useEffect(() => {
    if (exchanged.current) return
    exchanged.current = true

    completeLogin(searchParams)
      .then((tokens) => {
        onSignedIn(tokens)
        navigate('/', { replace: true })
      })
      .catch((err: unknown) => setError(err instanceof Error ? err.message : 'The sign in failed'))
  }, [searchParams, navigate, onSignedIn])

  if (error) {
    return (
      <div className="auth-wrap">
        <div className="hero">
          <h1>Sign in did not complete</h1>
          <div className="alert error" role="alert">
            {error}
          </div>
          <button className="btn" onClick={() => navigate('/', { replace: true })}>
            Start again
          </button>
        </div>
      </div>
    )
  }

  return <div className="empty" style={{ paddingTop: '25vh' }}>Exchanging the authorization code...</div>
}
