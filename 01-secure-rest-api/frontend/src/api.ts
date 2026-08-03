const API_BASE_URL = import.meta.env.VITE_API_BASE_URL ?? 'http://localhost:8080'

export type Role = 'USER' | 'MANAGER' | 'ADMIN'
export type TaskStatus = 'TODO' | 'IN_PROGRESS' | 'DONE'

export interface User {
  id: number
  email: string
  displayName: string
  roles: Role[]
}

export interface TokenResponse {
  accessToken: string
  refreshToken: string
  tokenType: string
  expiresInSeconds: number
  user: User
}

export interface Task {
  id: number
  title: string
  description: string | null
  status: TaskStatus
  ownerEmail: string
  createdAt: string
  updatedAt: string
}

export interface Page<T> {
  content: T[]
  totalElements: number
  totalPages: number
  number: number
}

export class ApiError extends Error {
  readonly status: number
  readonly fieldErrors?: Record<string, string>

  constructor(status: number, message: string, fieldErrors?: Record<string, string>) {
    super(message)
    this.status = status
    this.fieldErrors = fieldErrors
  }
}

interface RequestOptions {
  method?: string
  body?: unknown
  token?: string | null
}

async function request<T>(path: string, options: RequestOptions = {}): Promise<T> {
  const headers: Record<string, string> = {}
  if (options.body !== undefined) headers['Content-Type'] = 'application/json'
  if (options.token) headers['Authorization'] = `Bearer ${options.token}`

  const response = await fetch(`${API_BASE_URL}${path}`, {
    method: options.method ?? 'GET',
    headers,
    body: options.body === undefined ? undefined : JSON.stringify(options.body),
  })

  if (response.status === 204) return undefined as T

  const text = await response.text()
  const payload = text ? JSON.parse(text) : null

  if (!response.ok) {
    throw new ApiError(
      response.status,
      payload?.message ?? `Request failed with status ${response.status}`,
      payload?.fieldErrors,
    )
  }
  return payload as T
}

export const api = {
  baseUrl: API_BASE_URL,

  register: (email: string, displayName: string, password: string) =>
    request<TokenResponse>('/api/auth/register', {
      method: 'POST',
      body: { email, displayName, password },
    }),

  login: (email: string, password: string) =>
    request<TokenResponse>('/api/auth/login', { method: 'POST', body: { email, password } }),

  refresh: (refreshToken: string) =>
    request<TokenResponse>('/api/auth/refresh', { method: 'POST', body: { refreshToken } }),

  logout: (token: string) => request<void>('/api/auth/logout', { method: 'POST', token }),

  me: (token: string) => request<User>('/api/auth/me', { token }),

  listTasks: (token: string) => request<Page<Task>>('/api/tasks?size=100', { token }),

  listAllTasks: (token: string) => request<Page<Task>>('/api/tasks/all?size=100', { token }),

  createTask: (token: string, title: string, description: string) =>
    request<Task>('/api/tasks', { method: 'POST', body: { title, description }, token }),

  updateTask: (token: string, task: Task) =>
    request<Task>(`/api/tasks/${task.id}`, {
      method: 'PUT',
      body: { title: task.title, description: task.description ?? '', status: task.status },
      token,
    }),

  deleteTask: (token: string, id: number) =>
    request<void>(`/api/tasks/${id}`, { method: 'DELETE', token }),

  listUsers: (token: string) => request<User[]>('/api/admin/users', { token }),

  setRoles: (token: string, id: number, roles: Role[]) =>
    request<User>(`/api/admin/users/${id}/roles`, { method: 'PUT', body: roles, token }),

  stats: (token: string) => request<Record<string, number>>('/api/admin/stats', { token }),
}
