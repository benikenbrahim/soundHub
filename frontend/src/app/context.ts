import type { useAccount } from '../features/account/useAccount'
import type { usePurchases } from '../features/purchases/usePurchases'
import type { Track } from '../features/catalog/api'
import { createContext, useContext } from 'react'
import type { usePlayer } from '../features/player/usePlayer'
import type { useLibrary } from '../features/library/useLibrary'

export type Panel = 'menu' | 'account' | 'notifications' | 'settings' | 'nowPlaying' | 'create' | { add: Track } | { checkout: Track; checkoutKey: string }

export const Hub = createContext<{
  account: ReturnType<typeof useAccount>
  purchases: ReturnType<typeof usePurchases>
  library: ReturnType<typeof useLibrary>
  player: ReturnType<typeof usePlayer>
  open: (panel: Panel | null) => void
} | null>(null)

export function useHub() {
  const state = useContext(Hub)
  if (!state) throw new Error('Missing SoundHub provider')
  return state
}
