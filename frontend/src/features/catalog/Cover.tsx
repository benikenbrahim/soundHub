import { useEffect, useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { api } from '../../shared/api'
import { useAuth } from '../auth/AuthContext'

export function Cover({ id, className }: { id?: string; className?: string }) {
  const { user } = useAuth()
  const { data } = useQuery({
    queryKey: ['cover', user?.uid, id],
    enabled: !!user && !!id,
    queryFn: async ({ signal }) => (await api(`/api/v1/tracks/${id}/cover`, { signal })).blob(),
    gcTime: 30_000,
  })
  const [url, setUrl] = useState('')
  useEffect(() => {
    if (!data) { setUrl(''); return }
    const src = URL.createObjectURL(data)
    setUrl(src)
    return () => URL.revokeObjectURL(src)
  }, [data])
  return <img className={className} src={url || '/soundhub.svg'} alt=""/>
}
