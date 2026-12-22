import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { api } from '../../shared/api'
import { useAuth } from '../auth/AuthContext'
import type { Order, Purchase } from './status'

export function usePurchases() {
  const { role, user } = useAuth()
  const client = useQueryClient()
  const key = ['purchases', user?.uid]
  const allowed = role === 'LISTENER' || role === 'ADMIN'
  const history = useQuery({
    queryKey: key,
    enabled: allowed,
    queryFn: async ({ signal }): Promise<Purchase[]> => {
      const response = await api('/api/v1/orders', { signal, cache: 'no-store' })
      return response.json()
    },
    staleTime: 0,
    refetchInterval: query => {
      if (query.state.error) return 10000
      const pending = query.state.data?.some(({ order }) =>
        order.status !== 'CANCELLED' && order.status !== 'COMPLETED')
      return pending ? 1500 : false
    },
  })
  const items = allowed ? history.data ?? [] : []
  const refresh = () => client.invalidateQueries({ queryKey: key })
  const checkout = useMutation({
    mutationFn: async ({ trackId, checkoutKey }: { trackId: string; checkoutKey: string }): Promise<Order> => {
      const response = await api('/api/v1/orders', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', 'Idempotency-Key': checkoutKey },
        body: JSON.stringify({ trackId, offer: 'PERSONAL' }),
      })
      return response.json()
    },
    onSettled: refresh,
  })
  const cancel = useMutation({
    mutationFn: (id: string) => api(`/api/v1/orders/${id}/cancel`, { method: 'POST' }),
    onSettled: refresh,
  })
  return { allowed, history, items, checkout, cancel }
}
