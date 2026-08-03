import { config } from './oauth'

export interface Message {
  id: number
  text: string
  author: string
  createdAt: string
}

export interface TokenView {
  subject: string
  issuer: string | null
  scopes: string[]
  roles: string[]
  audience: string[]
  issuedAt: string
  expiresAt: string
}

export class ApiError extends Error {
  readonly status: number

  constructor(status: number, message: string) {
    super(message)
    this.status = status
  }
}

async function call<T>(path: string, accessToken: string, init: RequestInit = {}): Promise<T> {
  const response = await fetch(`${config.apiBaseUrl}${path}`, {
    ...init,
    headers: {
      ...(init.body ? { 'Content-Type': 'application/json' } : {}),
      Authorization: `Bearer ${accessToken}`,
    },
  })

  if (response.status === 204) return undefined as T

  if (!response.ok) {
    // A 403 here is the interesting case: the token is valid but lacks the scope for this call.
    const message =
      response.status === 403
        ? 'The token is valid but does not carry the scope this endpoint requires.'
        : response.status === 401
          ? 'The access token was rejected. It may have expired.'
          : `Request failed with status ${response.status}`
    throw new ApiError(response.status, message)
  }

  return (await response.json()) as T
}

export const api = {
  profile: (token: string) => call<TokenView>('/api/profile', token),
  listMessages: (token: string) => call<Message[]>('/api/messages', token),
  postMessage: (token: string, text: string) =>
    call<Message>('/api/messages', token, { method: 'POST', body: JSON.stringify({ text }) }),
  deleteMessage: (token: string, id: number) =>
    call<void>(`/api/messages/${id}`, token, { method: 'DELETE' }),
}
