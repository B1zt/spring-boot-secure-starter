import { useCallback, useEffect, useState } from 'react'
import { ApiError, api, type Task, type TaskStatus } from '../api'
import { useAuth } from '../auth'
import { Alert, StatusBadge } from '../components'

const NEXT_STATUS: Record<TaskStatus, TaskStatus> = {
  TODO: 'IN_PROGRESS',
  IN_PROGRESS: 'DONE',
  DONE: 'TODO',
}

export default function TasksPage() {
  const { accessToken, user, hasRole } = useAuth()
  const [tasks, setTasks] = useState<Task[]>([])
  const [scope, setScope] = useState<'mine' | 'all'>('mine')
  const [title, setTitle] = useState('')
  const [description, setDescription] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [loading, setLoading] = useState(true)

  const canSeeAll = hasRole('MANAGER') || hasRole('ADMIN')

  const load = useCallback(async () => {
    if (!accessToken) return
    setLoading(true)
    setError(null)
    try {
      const page = scope === 'all' ? await api.listAllTasks(accessToken) : await api.listTasks(accessToken)
      setTasks(page.content)
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not load tasks')
    } finally {
      setLoading(false)
    }
  }, [accessToken, scope])

  useEffect(() => {
    void load()
  }, [load])

  async function addTask(event: React.FormEvent) {
    event.preventDefault()
    if (!accessToken || !title.trim()) return
    try {
      await api.createTask(accessToken, title.trim(), description.trim())
      setTitle('')
      setDescription('')
      await load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not create the task')
    }
  }

  async function cycleStatus(task: Task) {
    if (!accessToken) return
    try {
      await api.updateTask(accessToken, { ...task, status: NEXT_STATUS[task.status] })
      await load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not update the task')
    }
  }

  async function remove(task: Task) {
    if (!accessToken) return
    try {
      await api.deleteTask(accessToken, task.id)
      await load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not delete the task')
    }
  }

  const counts = {
    total: tasks.length,
    open: tasks.filter((t) => t.status !== 'DONE').length,
    done: tasks.filter((t) => t.status === 'DONE').length,
  }

  return (
    <main className="page">
      <div className="page-head">
        <h1>Tasks</h1>
        <p>
          Every request below carries the JWT access token. The API only returns rows the token is
          allowed to see.
        </p>
      </div>

      {error && <Alert kind="error">{error}</Alert>}

      <div className="stat-row">
        <div className="stat">
          <div className="stat-label">Visible</div>
          <div className="stat-value">{counts.total}</div>
        </div>
        <div className="stat">
          <div className="stat-label">Open</div>
          <div className="stat-value">{counts.open}</div>
        </div>
        <div className="stat">
          <div className="stat-label">Done</div>
          <div className="stat-value">{counts.done}</div>
        </div>
      </div>

      <div className="card">
        <h2 className="card-title">New task</h2>
        <form onSubmit={addTask}>
          <div className="field">
            <label htmlFor="title">Title</label>
            <input
              id="title"
              value={title}
              maxLength={200}
              placeholder="Rotate the JWT signing key"
              onChange={(e) => setTitle(e.target.value)}
            />
          </div>
          <div className="field">
            <label htmlFor="description">Description</label>
            <textarea
              id="description"
              rows={2}
              maxLength={2000}
              value={description}
              onChange={(e) => setDescription(e.target.value)}
            />
          </div>
          <button className="btn" type="submit" disabled={!title.trim()}>
            Add task
          </button>
        </form>
      </div>

      <div className="card">
        <div
          style={{
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'space-between',
            marginBottom: '0.5rem',
            gap: '1rem',
            flexWrap: 'wrap',
          }}
        >
          <h2 className="card-title" style={{ margin: 0 }}>
            {scope === 'all' ? 'All tasks in the system' : `Tasks owned by ${user?.email}`}
          </h2>
          {canSeeAll && (
            <div className="tab-row" style={{ margin: 0, width: 'auto' }}>
              <button
                role="tab"
                aria-selected={scope === 'mine'}
                onClick={() => setScope('mine')}
                style={{ padding: '0.35rem 0.9rem' }}
              >
                Mine
              </button>
              <button
                role="tab"
                aria-selected={scope === 'all'}
                onClick={() => setScope('all')}
                style={{ padding: '0.35rem 0.9rem' }}
              >
                Everyone
              </button>
            </div>
          )}
        </div>

        {loading ? (
          <div className="empty">Loading...</div>
        ) : tasks.length === 0 ? (
          <div className="empty">No tasks yet. Add one above.</div>
        ) : (
          <ul className="task-list">
            {tasks.map((task) => (
              <li className="task-item" key={task.id}>
                <div className="task-main">
                  <div className={`task-title ${task.status === 'DONE' ? 'done' : ''}`}>
                    {task.title}
                  </div>
                  {task.description && <div className="task-desc">{task.description}</div>}
                  <div className="task-meta">
                    #{task.id} &middot; {task.ownerEmail} &middot;{' '}
                    {new Date(task.updatedAt).toLocaleString()}
                  </div>
                </div>
                <div className="task-actions">
                  <StatusBadge status={task.status} />
                  <button
                    className="btn ghost"
                    onClick={() => cycleStatus(task)}
                    title="Advance the status"
                  >
                    Advance
                  </button>
                  <button className="btn danger" onClick={() => remove(task)}>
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
