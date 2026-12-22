import { api } from '../../shared/api'

export interface Track {
  id: string
  title: string
  artist: string | null
  genre: string | null
  description: string | null
  classification: 'FREE' | 'PREMIUM'
  status: 'DRAFT' | 'PUBLISHED' | 'ARCHIVED'
  createdAt: string
}

export const pageSize = 20
export type Filters = { q?: string; artist?: string; genre?: string; classification?: string }

export async function publishedTracks(filters: Filters, page: number, signal: AbortSignal): Promise<Track[]> {
  const params = new URLSearchParams({ ...filters, size: String(pageSize), page: String(page) })
  return (await api(`/api/v1/tracks?${params}`, { signal })).json()
}

export function trackQuery(uid: string, id: string) {
  return {
    queryKey: ['track', uid, id],
    queryFn: async ({ signal }: { signal: AbortSignal }): Promise<Track> => {
      if (!/^[a-f0-9-]{36}$/i.test(id)) throw new Error('Invalid track ID')
      return (await api(`/api/v1/tracks/${id}`, { signal })).json()
    },
  }
}

export async function audioFor(track: Track, signal: AbortSignal) {
  const response = await api(`/api/v1/tracks/${track.id}/audio`, {
    signal, cache: 'no-store', headers: { Prefer: 'preview-if-locked' },
  })
  return {
    preview: response.headers.get('Preference-Applied') === 'preview-if-locked',
    blob: await response.blob(),
  }
}
