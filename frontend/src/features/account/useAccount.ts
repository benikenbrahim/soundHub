import { useEffect, useState } from 'react'
import { useAuth } from '../auth/AuthContext'
import type { Notice, Profile } from './data'

// SessionShell is keyed by UID. Each session owns exactly one pair of listeners.
export function useAccount() {
  const uid = useAuth().user?.uid
  const [profile, setProfile] = useState<Profile | null>()
  const [notices, setNotices] = useState<Notice[] | null>()
  const [avatar, setAvatar] = useState('')
  const [attempt, retry] = useState(0)

  useEffect(() => {
    if (!uid) return
    let active = true
    let stop: (() => void) | undefined
    import('./data').then(data => {
      if (active) stop = data.subscribe(uid, setProfile, setNotices)
    }).catch(() => {
      if (active) { setProfile(null); setNotices(null) }
    })
    return () => { active = false; stop?.() }
  }, [uid, attempt])

  useEffect(() => {
    setAvatar('')
    if (!uid || !profile?.avatarVersion) return
    let active = true
    let url: string | undefined
    import('./data').then(data => data.loadPicture(uid)).then(blob => {
      if (active) {
        url = URL.createObjectURL(blob)
        setAvatar(url)
      }
    }).catch(() => { if (active) setAvatar('error') })
    return () => { active = false; if (url) URL.revokeObjectURL(url) }
  }, [uid, profile?.avatarVersion, attempt])

  return { profile, notices, avatar, retry: () => retry(n => n + 1),
    unread: notices?.filter(n => !n.read).length ?? 0 }
}
