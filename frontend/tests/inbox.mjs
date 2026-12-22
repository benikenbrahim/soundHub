import test from 'node:test'
import assert from 'node:assert/strict'
import { inboxItems } from '../src/features/account/inbox.ts'

const items = Object.freeze([true, false, true, false].map((read, id) => ({ id, read })))

test('unread filter preserves newest-first order regardless of preference', () => {
  for (const priority of [false, true]) {
    assert.deepEqual(inboxItems(items, true, priority).map(x => x.id), [1, 3])
  }
})

test('unread-first preference does not reorder the shared notification history', () => {
  assert.deepEqual(inboxItems(items, false, true).map(x => x.id), [1, 3, 0, 2])
  assert.deepEqual(inboxItems(items, false).map(x => x.id), [0, 1, 2, 3])
})
