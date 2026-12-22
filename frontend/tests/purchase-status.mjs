import assert from 'node:assert/strict'
import test from 'node:test'
import { active, stateOf } from '../src/features/purchases/status.ts'

const purchase = (status, events = [], licenseId = null) => ({ order: { status, licenseId }, events })

test('payment alone is pending and does not unlock audio', () => {
  for (const status of ['ACCEPTED', 'PAID']) {
    assert.equal(stateOf(purchase(status)).label, 'Pending')
    assert.equal(active(purchase(status)), false)
  }
})

test('confirmation requires a completed order and access requires a license', () => {
  assert.equal(stateOf(purchase('COMPLETED')).label, 'Confirmed')
  assert.equal(active(purchase('COMPLETED')), false)
  assert.equal(active(purchase('COMPLETED', ['LICENSE_ISSUED'], 'license')), true)
  assert.equal(active(purchase('CANCELLING', ['LICENSE_ISSUED'], 'license')), false)
  assert.equal(active(purchase('CANCELLED', ['LICENSE_REVOKED'], 'license')), false)
})

test('payment failures remain visible after reservation release', () => {
  const failed = purchase('CANCELLED', ['PAYMENT_FAILED', 'RESERVATION_RELEASED'])
  assert.equal(stateOf(failed).label, 'Failed')
  assert.match(stateOf(failed).detail, /Payment failed/)
})

test('only a confirmed refund is labelled refunded', () => {
  const failed = purchase('CANCELLED', ['LICENSE_FAILED'])
  assert.equal(stateOf(failed).label, 'Failed')
  failed.events.push('PAYMENT_REFUNDED')
  assert.equal(stateOf(failed).label, 'Refunded')
  assert.match(stateOf(failed).detail, /License issuance failed/)
})

test('customer cancellation and expiry are distinguished', () => {
  assert.equal(stateOf(purchase('CANCELLED', ['CANCELLATION_REQUESTED'])).label, 'Cancelled')
  assert.match(stateOf(purchase('CANCELLED', ['RESERVATION_EXPIRED'])).detail, /expired/)
})
