type OrderStatus = 'ACCEPTED' | 'PAID' | 'PAYMENT_FAILED' | 'LICENSE_FAILED' | 'COMPLETED' | 'CANCELLING' | 'CANCELLED'
export interface Order {
  id: string
  trackId: string
  status: OrderStatus
  createdAt: string
  licenseId: string | null
}

export interface Purchase {
  order: Order
  expiresAt: string | null
  events: string[]
}

export function active(purchase: Purchase) {
  return purchase.order.status === 'COMPLETED' && !!purchase.order.licenseId && !purchase.events.includes('LICENSE_REVOKED')
}

export function stateOf({ order, events }: Purchase) {
  const expired = events.includes('RESERVATION_EXPIRED')
  const failed = events.includes('PAYMENT_FAILED') || order.status === 'PAYMENT_FAILED'
  const licenseFailed = events.includes('LICENSE_FAILED') || order.status === 'LICENSE_FAILED'
  const refunded = events.includes('PAYMENT_REFUNDED')
  const cancelled = order.status === 'CANCELLED'
  const reason = expired ? 'Reservation expired' : failed ? 'Payment failed' : licenseFailed ? 'License issuance failed' : ''
  if (order.status === 'COMPLETED') return { label: 'Confirmed', detail: 'Payment received · License issued' }
  if (cancelled) {
    const label = refunded ? 'Refunded' : failed || licenseFailed ? 'Failed' : 'Cancelled'
    return { label, detail: [reason, 'Order cancelled'].filter(Boolean).join(' · ') }
  }
  if (failed || licenseFailed) return { label: 'Failed', detail: reason + ' · Cancellation in progress' }
  if (order.status === 'CANCELLING') return { label: 'Pending', detail: reason || 'Cancelling order' }
  return { label: 'Pending', detail: order.status === 'PAID' ? 'Payment received · Issuing license' : 'Processing simulated payment' }
}
