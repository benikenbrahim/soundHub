import { useAuth } from '../auth/AuthContext'
import { useEffect, useState } from 'react'

function useSaved<T>(name: string, initial: T) {

  const { user } = useAuth()
  const key = user ? 'soundhub:user:' + user.uid + ':' + name : 'soundhub:' + name
  function load(): T {
    try {
      const saved = localStorage.getItem(key)
      return saved ? JSON.parse(saved) : initial
    } catch {
      return initial
    }
  }

  const [value, setValue] = useState<T>(load)
  useEffect(() => {
    try {
      localStorage.setItem(key, JSON.stringify(value))
    } catch {
      // Private browsing can limit storage. In-memory controls still work.
    }
  }, [key, value])
  return [value, setValue] as const
}

function toggle(list: string[], id: string) {
  return list.includes(id) ? list.filter(item => item !== id) : [id, ...list]
}

interface Playlist { name: string; ids: string[] }

// Old local previews used numeric indexes that do not identify catalog tracks.
function realIds(ids: string[]) {
  return ids.filter(id => typeof id === 'string' && /^[a-f0-9-]{36}$/i.test(id))
}

export function useLibrary() {
  const [liked, setLiked] = useSaved<string[]>('liked', [])
  const [recent, setRecent] = useSaved<string[]>('recent', [])
  const [lists, setLists] = useSaved<Playlist[]>('lists', [])
  return {
    liked: realIds(liked), recent: realIds(recent),
    lists: lists.map(list => ({ name: list.name, ids: realIds(list.ids) })),
    like: (id: string) => setLiked(old => toggle(old, id)),
    remember: (id: string) => setRecent(old => [id, ...old.filter(n => n !== id)]),
    create: (list: Playlist) => setLists(old => [...old, list]),
    toggleTrack: (index: number, id: string) => setLists(old =>
      old.map((list, i) => index === i ? { ...list, ids: toggle(list.ids, id) } : list)),
  }
}
