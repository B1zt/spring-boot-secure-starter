import { createContext, useCallback, useContext, useEffect, useMemo, useState } from 'react'
import type { ReactNode } from 'react'
import { api, type Role, type TokenResponse, type User } from './api'

const STORAGE_KEY = 'secure-api-session'

interface Session {
  accessToken: string
  refreshToken: string
  user: User
}

interface AuthContextValue {
  user: User | null
  accessToken: string | null
  ready: boolean
  hasRole: (role: Role) => boolean
  login: (email: string, password: string) => Promise<void>
  register: (email: string, displayName: string, password: string) => Promise<void>
  refresh: () => Promise<void>
  logout: () => Promise<void>
}

const AuthContext = createContext<AuthContextValue | null>(null)

function readStoredSession(): Session | null {
  const raw = localStorage.getItem(STORAGE_KEY)
  if (!raw) return null
  try {
    return JSON.parse(raw) as Session
  } catch {
    localStorage.removeItem(STORAGE_KEY)
    return null
  }
}

export function AuthProvider({ children }: { children: ReactNode }) {
  const [session, setSession] = useState<Session | null>(null)
  const [ready, setReady] = useState(false)

  const store = useCallback((tokens: TokenResponse) => {
    const next: Session = {
      accessToken: tokens.accessToken,
      refreshToken: tokens.refreshToken,
      user: tokens.user,
    }
    localStorage.setItem(STORAGE_KEY, JSON.stringify(next))
    setSession(next)
  }, [])

  // On load, trade the stored refresh token for a fresh access token. The old refresh token is
  // revoked server side by that call, which is exactly the rotation behaviour we want to show.
  useEffect(() => {
    const stored = readStoredSession()
    if (!stored) {
      setReady(true)
      return
    }
    api
      .refresh(stored.refreshToken)
      .then(store)
      .catch(() => localStorage.removeItem(STORAGE_KEY))
      .finally(() => setReady(true))
  }, [store])

  const value = useMemo<AuthContextValue>(
    () => ({
      user: session?.user ?? null,
      accessToken: session?.accessToken ?? null,
      ready,
      hasRole: (role) => Boolean(session?.user.roles.includes(role)),
      login: async (email, password) => store(await api.login(email, password)),
      register: async (email, displayName, password) =>
        store(await api.register(email, displayName, password)),
      refresh: async () => {
        if (!session) return
        store(await api.refresh(session.refreshToken))
      },
      logout: async () => {
        if (session) {
          await api.logout(session.accessToken).catch(() => undefined)
        }
        localStorage.removeItem(STORAGE_KEY)
        setSession(null)
      },
    }),
    [session, ready, store],
  )

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}

export function useAuth(): AuthContextValue {
  const context = useContext(AuthContext)
  if (!context) throw new Error('useAuth must be used inside AuthProvider')
  return context
}
