import test from 'node:test'
import assert from 'node:assert/strict'
import { summarize } from '../src/features/admin/summary.ts'

const now = Date.parse('2026-01-04T18:00:00Z')
function track(createdAt, artist, classification = 'FREE', status = 'PUBLISHED') {
  return { createdAt, artist, classification, status }
}
const tracks = [
  track('2025-12-28T23:59:59Z', 'River'),
  track('2025-12-29T00:00:00Z', 'River', 'PREMIUM'),
  track('2025-12-31T21:00:00-05:00', ' River '),
  track('2026-01-01T08:00:00Z', null),
  track('2026-01-02T08:00:00Z', 'Echo', 'PREMIUM', 'DRAFT'),
  track('2026-01-02T08:00:00Z', 'Echo', 'FREE', 'ARCHIVED'),
  track('2026-01-04T08:00:00Z', 'Echo', 'PREMIUM'),
]
test('published KPIs, UTC ranges, month boundaries, missing credits and empty catalog', () => {
  const week = summarize(tracks, 7, now)
  assert.equal(week.visible.length, 4)
  assert.equal(week.free, 2)
  assert.equal(week.premium, 2)
  assert.deepEqual(week.credits, [['River', 2], ['Echo', 1]])
  assert.deepEqual(week.timeline.map(bucket => bucket.count), [1,0,0,2,0,0,1])
  assert.deepEqual(summarize(tracks, 0, now).timeline, [
    { date: '2025-12', count: 2 }, { date: '2026-01', count: 3 },
  ])
  assert.deepEqual(summarize([], 0, now), { visible: [], free: 0, premium: 0, credits: [], timeline: [] })
})
