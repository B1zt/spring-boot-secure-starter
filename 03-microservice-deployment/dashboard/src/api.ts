/**
 * Every call goes through the gateway. The dashboard does not know the addresses of the individual
 * services, which is the point of having a single entry point.
 */
export const GATEWAY_URL = import.meta.env.VITE_GATEWAY_URL ?? 'http://localhost:8080'

export interface StockLevel {
  sku: string
  available: number
}

export interface Order {
  id: number
  sku: string
  quantity: number
  status: 'CONFIRMED' | 'REJECTED'
  detail: string
  createdAt: string
}

export interface PlaceOrderOutcome {
  httpStatus: number
  order: Order | null
  message: string
}

export interface HealthReport {
  status: 'UP' | 'DOWN' | 'UNKNOWN'
  detail: string
}

async function readJson(response: Response): Promise<unknown> {
  const text = await response.text()
  if (!text) return null
  try {
    return JSON.parse(text)
  } catch {
    return null
  }
}

export async function gatewayHealth(): Promise<HealthReport> {
  try {
    const response = await fetch(`${GATEWAY_URL}/actuator/health`)
    const body = (await readJson(response)) as { status?: string } | null
    return {
      status: body?.status === 'UP' ? 'UP' : 'DOWN',
      detail: response.ok ? 'Routing traffic' : `HTTP ${response.status}`,
    }
  } catch {
    return { status: 'DOWN', detail: 'Gateway unreachable' }
  }
}

/**
 * Probes a downstream service by calling one of its endpoints through the gateway. A 503 here means the
 * gateway answered but the service behind it did not, which is exactly what the fallback route reports.
 */
export async function downstreamHealth(path: string): Promise<HealthReport> {
  try {
    const response = await fetch(`${GATEWAY_URL}${path}`)
    if (response.ok) return { status: 'UP', detail: 'Responding through the gateway' }
    if (response.status === 503) return { status: 'DOWN', detail: 'Circuit breaker fallback' }
    return { status: 'UNKNOWN', detail: `HTTP ${response.status}` }
  } catch {
    return { status: 'DOWN', detail: 'No response' }
  }
}

export async function listInventory(): Promise<StockLevel[]> {
  const response = await fetch(`${GATEWAY_URL}/api/inventory`)
  if (!response.ok) throw new Error(`Inventory returned HTTP ${response.status}`)
  return (await response.json()) as StockLevel[]
}

export async function listOrders(): Promise<Order[]> {
  const response = await fetch(`${GATEWAY_URL}/api/orders`)
  if (!response.ok) throw new Error(`Orders returned HTTP ${response.status}`)
  return (await response.json()) as Order[]
}

/**
 * Places an order and reports the status code as well as the body. The code is the interesting part:
 * 201 confirmed, 409 no stock, 503 inventory could not be reached.
 */
export async function placeOrder(sku: string, quantity: number): Promise<PlaceOrderOutcome> {
  const response = await fetch(`${GATEWAY_URL}/api/orders`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ sku, quantity }),
  })

  const body = (await readJson(response)) as Order | null

  const message =
    response.status === 201
      ? 'Order confirmed, stock reserved.'
      : response.status === 409
        ? 'Rejected: not enough stock for that quantity.'
        : response.status === 503
          ? 'The inventory service could not be reached, so the order was not taken.'
          : response.status === 400
            ? 'The request was rejected by validation.'
            : `Unexpected status ${response.status}.`

  return { httpStatus: response.status, order: body, message }
}
