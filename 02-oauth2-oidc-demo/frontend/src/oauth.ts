/**
 * Authorization Code flow with PKCE, written out by hand so every step of the exchange is visible.
 *
 * The client is public: it has no secret. PKCE is what stops an intercepted authorization code from
 * being redeemed by anyone else, because the code can only be exchanged by whoever holds the original
 * verifier.
 */

export const config = {
  issuer: import.meta.env.VITE_ISSUER ?? 'http://127.0.0.1:9000',
  clientId: import.meta.env.VITE_CLIENT_ID ?? 'spa-client',
  apiBaseUrl: import.meta.env.VITE_API_BASE_URL ?? 'http://127.0.0.1:9090',
  scope: 'openid profile email messages.read messages.write',
  get redirectUri() {
    return `${window.location.origin}/callback`
  },
}

export interface ProviderMetadata {
  issuer: string
  authorization_endpoint: string
  token_endpoint: string
  userinfo_endpoint: string
  jwks_uri: string
  end_session_endpoint?: string
}

export interface TokenSet {
  accessToken: string
  idToken?: string
  refreshToken?: string
  expiresAt: number
  scope?: string
}

const PENDING_KEY = 'pkce-pending'
const TOKENS_KEY = 'oidc-tokens'

interface PendingAuthorization {
  codeVerifier: string
  state: string
  silent: boolean
}

let cachedMetadata: ProviderMetadata | null = null

/**
 * Reads the endpoints from the provider's discovery document rather than hard coding them, which is
 * what lets the same app point at any compliant provider by changing one URL.
 */
export async function discover(): Promise<ProviderMetadata> {
  if (cachedMetadata) return cachedMetadata
  const response = await fetch(`${config.issuer}/.well-known/openid-configuration`)
  if (!response.ok) {
    throw new Error(`Discovery failed with status ${response.status}. Is the provider running?`)
  }
  cachedMetadata = (await response.json()) as ProviderMetadata
  return cachedMetadata
}

function randomUrlSafeString(byteLength: number): string {
  const bytes = new Uint8Array(byteLength)
  crypto.getRandomValues(bytes)
  return base64UrlEncode(bytes)
}

function base64UrlEncode(bytes: Uint8Array): string {
  let binary = ''
  bytes.forEach((byte) => {
    binary += String.fromCharCode(byte)
  })
  return btoa(binary).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '')
}

async function sha256Challenge(verifier: string): Promise<string> {
  const digest = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(verifier))
  return base64UrlEncode(new Uint8Array(digest))
}

/**
 * Starts the flow. The verifier stays in this browser; only its SHA-256 hash travels to the provider,
 * so the value that unlocks the code is never in the URL or the server logs.
 *
 * With `silent` the request carries `prompt=none`, which asks the provider to reuse the existing
 * session and fail rather than show a login form. That is how this app renews an access token, since a
 * public client is not given a refresh token.
 */
export async function beginLogin(options: { silent?: boolean } = {}): Promise<void> {
  const metadata = await discover()
  const codeVerifier = randomUrlSafeString(48)
  const state = randomUrlSafeString(16)
  const codeChallenge = await sha256Challenge(codeVerifier)

  const pending: PendingAuthorization = { codeVerifier, state, silent: Boolean(options.silent) }
  sessionStorage.setItem(PENDING_KEY, JSON.stringify(pending))

  const url = new URL(metadata.authorization_endpoint)
  url.searchParams.set('response_type', 'code')
  url.searchParams.set('client_id', config.clientId)
  url.searchParams.set('redirect_uri', config.redirectUri)
  url.searchParams.set('scope', config.scope)
  url.searchParams.set('state', state)
  url.searchParams.set('code_challenge', codeChallenge)
  url.searchParams.set('code_challenge_method', 'S256')
  if (options.silent) {
    url.searchParams.set('prompt', 'none')
  }

  window.location.assign(url.toString())
}

/**
 * Finishes the flow: checks the state, then trades the code plus the original verifier for tokens.
 */
export async function completeLogin(searchParams: URLSearchParams): Promise<TokenSet> {
  const raw = sessionStorage.getItem(PENDING_KEY)
  sessionStorage.removeItem(PENDING_KEY)
  if (!raw) {
    throw new Error('No authorization was in progress in this browser tab.')
  }
  const pending = JSON.parse(raw) as PendingAuthorization

  const error = searchParams.get('error')
  if (error) {
    const description = searchParams.get('error_description')
    throw new Error(description ? `${error}: ${description}` : error)
  }

  const returnedState = searchParams.get('state')
  // The state check is what makes a forged callback useless to an attacker.
  if (returnedState !== pending.state) {
    throw new Error('The state parameter did not match. The callback was not the one we started.')
  }

  const code = searchParams.get('code')
  if (!code) {
    throw new Error('The provider did not return an authorization code.')
  }

  const metadata = await discover()
  const body = new URLSearchParams({
    grant_type: 'authorization_code',
    code,
    redirect_uri: config.redirectUri,
    client_id: config.clientId,
    code_verifier: pending.codeVerifier,
  })

  const response = await fetch(metadata.token_endpoint, {
    method: 'POST',
    headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
    body,
  })

  const payload = await response.json()
  if (!response.ok) {
    throw new Error(payload.error_description ?? payload.error ?? 'The token exchange failed.')
  }

  const tokens: TokenSet = {
    accessToken: payload.access_token,
    idToken: payload.id_token,
    refreshToken: payload.refresh_token,
    expiresAt: Date.now() + Number(payload.expires_in ?? 300) * 1000,
    scope: payload.scope,
  }
  storeTokens(tokens)
  return tokens
}

export function storeTokens(tokens: TokenSet): void {
  sessionStorage.setItem(TOKENS_KEY, JSON.stringify(tokens))
}

export function readTokens(): TokenSet | null {
  const raw = sessionStorage.getItem(TOKENS_KEY)
  if (!raw) return null
  try {
    const tokens = JSON.parse(raw) as TokenSet
    return tokens.expiresAt > Date.now() ? tokens : null
  } catch {
    sessionStorage.removeItem(TOKENS_KEY)
    return null
  }
}

export function clearTokens(): void {
  sessionStorage.removeItem(TOKENS_KEY)
}

/**
 * Ends the session at the provider as well as locally. Clearing only the local tokens would leave the
 * provider session open, so the next sign in would silently succeed with no prompt.
 */
export async function logout(idToken?: string): Promise<void> {
  const metadata = await discover()
  clearTokens()

  if (!metadata.end_session_endpoint) {
    window.location.assign('/')
    return
  }

  const url = new URL(metadata.end_session_endpoint)
  url.searchParams.set('post_logout_redirect_uri', window.location.origin)
  url.searchParams.set('client_id', config.clientId)
  if (idToken) {
    url.searchParams.set('id_token_hint', idToken)
  }
  window.location.assign(url.toString())
}

export interface DecodedJwt {
  header: Record<string, unknown>
  payload: Record<string, unknown>
}

/**
 * Decodes a JWT for display only. A client may read an id token it received over a verified channel,
 * but it must never treat a decoded access token as proof of anything; only the resource server
 * verifies signatures.
 */
export function decodeJwt(token: string): DecodedJwt | null {
  const parts = token.split('.')
  if (parts.length < 2) return null
  try {
    const parse = (segment: string) =>
      JSON.parse(
        decodeURIComponent(
          atob(segment.replace(/-/g, '+').replace(/_/g, '/'))
            .split('')
            .map((char) => `%${`00${char.charCodeAt(0).toString(16)}`.slice(-2)}`)
            .join(''),
        ),
      ) as Record<string, unknown>
    return { header: parse(parts[0]), payload: parse(parts[1]) }
  } catch {
    return null
  }
}
