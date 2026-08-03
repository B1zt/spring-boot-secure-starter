import { useCallback, useEffect, useState } from 'react'
import {
  GATEWAY_URL,
  downstreamHealth,
  gatewayHealth,
  listInventory,
  listOrders,
  placeOrder,
  type HealthReport,
  type Order,
  type PlaceOrderOutcome,
  type StockLevel,
} from './api'

const SERVICES = [
  { name: 'gateway-service', port: 8080, probe: null },
  { name: 'order-service', port: 8081, probe: '/api/orders' },
  { name: 'inventory-service', port: 8082, probe: '/api/inventory' },
] as const

function HealthDot({ status }: { status: HealthReport['status'] }) {
  const color =
    status === 'UP' ? 'var(--success)' : status === 'DOWN' ? 'var(--danger)' : 'var(--warning)'
  return (
    <span
      aria-label={status}
      style={{
        display: 'inline-block',
        width: 9,
        height: 9,
        borderRadius: '50%',
        background: color,
        marginRight: 8,
        flexShrink: 0,
      }}
    />
  )
}

export default function App() {
  const [health, setHealth] = useState<Record<string, HealthReport>>({})
  const [inventory, setInventory] = useState<StockLevel[]>([])
  const [orders, setOrders] = useState<Order[]>([])
  const [sku, setSku] = useState('SKU-KEYBOARD')
  const [quantity, setQuantity] = useState(1)
  const [outcome, setOutcome] = useState<PlaceOrderOutcome | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [loading, setLoading] = useState(true)

  const refresh = useCallback(async () => {
    const reports: Record<string, HealthReport> = {}
    reports['gateway-service'] = await gatewayHealth()
    for (const service of SERVICES) {
      if (service.probe) {
        reports[service.name] = await downstreamHealth(service.probe)
      }
    }
    setHealth(reports)

    try {
      const [stock, placed] = await Promise.all([listInventory(), listOrders()])
      setInventory(stock)
      setOrders(placed)
      setError(null)
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not reach the gateway')
    } finally {
      setLoading(false)
    }
  }, [])

  useEffect(() => {
    void refresh()
    const timer = setInterval(() => void refresh(), 10000)
    return () => clearInterval(timer)
  }, [refresh])

  async function submit(event: React.FormEvent) {
    event.preventDefault()
    setOutcome(await placeOrder(sku, quantity))
    await refresh()
  }

  const upCount = Object.values(health).filter((report) => report.status === 'UP').length

  return (
    <div className="app-shell">
      <header className="topbar">
        <div className="brand">
          <div className="brand-mark">MS</div>
          Shop Operations
        </div>
        <nav className="nav">
          <a href={`${GATEWAY_URL}/actuator/health`} target="_blank" rel="noreferrer">
            Gateway health
          </a>
          <a href={`${GATEWAY_URL}/actuator/gateway/routes`} target="_blank" rel="noreferrer">
            Routes
          </a>
          <a href={`${GATEWAY_URL}/actuator/prometheus`} target="_blank" rel="noreferrer">
            Metrics
          </a>
        </nav>
      </header>

      <main className="page">
        <div className="page-head">
          <h1>Three services behind one gateway</h1>
          <p>
            The dashboard only knows <code>{GATEWAY_URL}</code>. Orders and inventory are reached by
            route, and the order service calls inventory itself before confirming anything.
          </p>
        </div>

        {error && (
          <div className="alert error" role="alert">
            {error}
          </div>
        )}

        <div className="stat-row">
          <div className="stat">
            <div className="stat-label">Services up</div>
            <div className="stat-value">
              {upCount}/{SERVICES.length}
            </div>
          </div>
          <div className="stat">
            <div className="stat-label">SKUs tracked</div>
            <div className="stat-value">{inventory.length}</div>
          </div>
          <div className="stat">
            <div className="stat-label">Orders taken</div>
            <div className="stat-value">{orders.length}</div>
          </div>
          <div className="stat">
            <div className="stat-label">Confirmed</div>
            <div className="stat-value">
              {orders.filter((order) => order.status === 'CONFIRMED').length}
            </div>
          </div>
        </div>

        <div className="card">
          <h2 className="card-title">Service health</h2>
          <div className="table-scroll">
            <table>
              <thead>
                <tr>
                  <th>Service</th>
                  <th>Port</th>
                  <th>Status</th>
                  <th>Detail</th>
                </tr>
              </thead>
              <tbody>
                {SERVICES.map((service) => {
                  const report = health[service.name] ?? { status: 'UNKNOWN' as const, detail: 'checking' }
                  return (
                    <tr key={service.name}>
                      <td style={{ fontFamily: 'var(--mono)', fontSize: '0.84rem' }}>{service.name}</td>
                      <td style={{ fontFamily: 'var(--mono)', fontSize: '0.84rem' }}>{service.port}</td>
                      <td>
                        <span style={{ display: 'inline-flex', alignItems: 'center' }}>
                          <HealthDot status={report.status} />
                          {report.status}
                        </span>
                      </td>
                      <td style={{ color: 'var(--text-muted)', fontSize: '0.85rem' }}>{report.detail}</td>
                    </tr>
                  )
                })}
              </tbody>
            </table>
          </div>
          <p style={{ fontSize: '0.8rem', color: 'var(--text-muted)', marginBottom: 0, marginTop: '1rem' }}>
            Stop one service with <code>docker compose stop inventory-service</code> and watch this turn
            red while the gateway keeps answering.
          </p>
        </div>

        <div className="grid-2">
          <div className="card">
            <h2 className="card-title">Place an order</h2>
            <form onSubmit={submit}>
              <div className="field">
                <label htmlFor="sku">SKU</label>
                <select id="sku" value={sku} onChange={(e) => setSku(e.target.value)}>
                  {(inventory.length > 0
                    ? inventory
                    : [{ sku: 'SKU-KEYBOARD', available: 0 }]
                  ).map((level) => (
                    <option key={level.sku} value={level.sku}>
                      {level.sku} ({level.available} available)
                    </option>
                  ))}
                </select>
              </div>
              <div className="field">
                <label htmlFor="quantity">Quantity</label>
                <input
                  id="quantity"
                  type="number"
                  min={1}
                  max={99}
                  value={quantity}
                  onChange={(e) => setQuantity(Number(e.target.value))}
                />
              </div>
              <button className="btn" type="submit">
                Place order
              </button>
            </form>

            {outcome && (
              <div
                className={`alert ${outcome.httpStatus === 201 ? 'info' : 'error'}`}
                style={{ marginTop: '1.25rem', marginBottom: 0 }}
              >
                <strong>HTTP {outcome.httpStatus}</strong> &middot; {outcome.message}
              </div>
            )}
          </div>

          <div className="card">
            <h2 className="card-title">Inventory</h2>
            {loading ? (
              <div className="empty">Loading...</div>
            ) : inventory.length === 0 ? (
              <div className="empty">No stock data. Is the inventory service running?</div>
            ) : (
              <div className="table-scroll">
                <table>
                  <thead>
                    <tr>
                      <th>SKU</th>
                      <th>Available</th>
                    </tr>
                  </thead>
                  <tbody>
                    {inventory.map((level) => (
                      <tr key={level.sku}>
                        <td style={{ fontFamily: 'var(--mono)', fontSize: '0.84rem' }}>{level.sku}</td>
                        <td>
                          <span className={`badge ${level.available === 0 ? 'status-TODO' : 'status-DONE'}`}>
                            {level.available}
                          </span>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </div>
        </div>

        <div className="card">
          <h2 className="card-title">Orders</h2>
          {orders.length === 0 ? (
            <div className="empty">No orders yet. Place one above.</div>
          ) : (
            <div className="table-scroll">
              <table>
                <thead>
                  <tr>
                    <th>#</th>
                    <th>SKU</th>
                    <th>Qty</th>
                    <th>Status</th>
                    <th>Detail</th>
                    <th>Taken</th>
                  </tr>
                </thead>
                <tbody>
                  {orders.map((order) => (
                    <tr key={order.id}>
                      <td>{order.id}</td>
                      <td style={{ fontFamily: 'var(--mono)', fontSize: '0.84rem' }}>{order.sku}</td>
                      <td>{order.quantity}</td>
                      <td>
                        <span
                          className={`badge ${order.status === 'CONFIRMED' ? 'status-DONE' : 'role-ADMIN'}`}
                        >
                          {order.status}
                        </span>
                      </td>
                      <td style={{ color: 'var(--text-muted)', fontSize: '0.85rem' }}>{order.detail}</td>
                      <td style={{ color: 'var(--text-muted)', fontSize: '0.82rem' }}>
                        {new Date(order.createdAt).toLocaleTimeString()}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>
      </main>

      <div className="footer-note">
        Spring Cloud Gateway &middot; circuit breaker fallbacks &middot; Docker &middot; Kubernetes
        &middot; refreshes every 10s
      </div>
    </div>
  )
}
