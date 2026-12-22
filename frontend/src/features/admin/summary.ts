import type { Track } from '../catalog/api'

const day = 86400000

export function summarize(tracks: Track[], days: number, now: number) {
  const today = Math.floor(now / day)
  const start = days ? today - days + 1 : -Infinity
  const visible = tracks.filter(track => {
    const created = Math.floor(Date.parse(track.createdAt) / day)
    return track.status === 'PUBLISHED' && created >= start && created <= today
  })
  const artists = new Map<string, number>()
  const buckets = new Map<string, number>()
  const daily = days > 0
  const key = (date: Date) => date.toISOString().slice(0, daily ? 10 : 7)
  for (let i = start; daily && i <= today; i++) buckets.set(key(new Date(i * day)), 0)
  for (const track of visible) {
    const credit = track.artist?.trim()
    if (credit) artists.set(credit, (artists.get(credit) ?? 0) + 1)
    const date = key(new Date(track.createdAt))
    buckets.set(date, (buckets.get(date) ?? 0) + 1)
  }
  const free = visible.filter(track => track.classification === 'FREE').length
  return {
    visible, free, premium: visible.length - free,
    credits: [...artists].sort(([a, x], [b, y]) => y - x || a.localeCompare(b)),
    timeline: [...buckets].sort(([a], [b]) => a.localeCompare(b)).map(([date, count]) => ({ date, count })),
  }
}
