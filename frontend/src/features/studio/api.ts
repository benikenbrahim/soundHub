import { api } from '../../shared/api'
import type { Track } from '../catalog/api'

export const tiers = ['standard', 'premium', 'exclusive'] as const
export type Tier = typeof tiers[number]
export interface Offer { price: number; inventory: number; available: boolean }
export type Pricing = { currency: string; listening: number | null } & Record<Tier, Offer | null>
export interface Release { track: Track; audio: boolean; cover: boolean; pricing: Pricing | null }
export interface Sale { trackId: string; soldAt: string; refundedAt: string | null }
export type Metadata = Pick<Track, 'title' | 'artist' | 'genre' | 'description' | 'classification'>
export type Transition = 'publish' | 'unpublish' | 'archive'

export async function releases(signal: AbortSignal): Promise<Release[]> {
  return (await api('/api/v1/tracks?scope=studio', { signal, cache: 'no-store' })).json()
}

export async function sales(signal: AbortSignal): Promise<Sale[]> {
  return (await api('/api/v1/orders?scope=studio', { signal, cache: 'no-store' })).json()
}

export async function save(id: string | undefined, metadata: Metadata, pricing: Pricing): Promise<Track> {
  return (await api(id ? `/api/v1/tracks/${id}` : '/api/v1/tracks', {
    method: id ? 'PUT' : 'POST', headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ ...metadata, pricing }),
  })).json()
}

export async function transition(id: string, action: Transition): Promise<Track> {
  return (await api(`/api/v1/tracks/${id}/${action}`, { method: 'POST' })).json()
}
