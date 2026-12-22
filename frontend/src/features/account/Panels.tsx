import { useState } from 'react'
import { Bell, Camera, Check, MailOpen } from 'lucide-react'
import { Link } from 'react-router-dom'
import { useHub } from '../../app/context'
import { useAuth } from '../auth/AuthContext'
import { inboxItems } from './inbox'
import type { Profile } from './data'
import './account.css'

function Retry() {
  const { account } = useHub()
  return <p role="alert">Unable to sync. <button className="underline" onClick={account.retry}>Try again</button></p>
}

function Editor({ uid, profile, fallback }: { uid: string; profile: Profile; fallback: string }) {
  const { account } = useHub()
  const [saving, setSaving] = useState(false)
  const [status, setStatus] = useState('')
  const [file, setFile] = useState<File>()
  return <form className="profile-editor" onSubmit={async e => {
    e.preventDefault()
    const fields = new FormData(e.currentTarget)
    const displayName = String(fields.get('name')).trim()
    if (!displayName) return setStatus('Enter a display name.')
    setSaving(true)
    setStatus(file ? 'Uploading picture…' : 'Saving…')
    try {
      const { saveProfile } = await import('./data')
      await saveProfile(uid, {
        displayName, bio: String(fields.get('bio')).trim(),
        showBadge: fields.has('badge'), unreadFirst: fields.has('first'),
      }, file)
      setFile(undefined)
      setStatus('Profile saved.')
    } catch { setStatus('Unable to save. Check your connection and try again.') }
    finally { setSaving(false) }
  }}>
    <fieldset disabled={saving}>
      <div className="flex items-center gap-4">
        {account.avatar && account.avatar !== 'error' ?
          <img className="portrait" alt="Profile picture" src={account.avatar}/> :
          <b className="portrait">{(profile.displayName || fallback)[0]?.toUpperCase()}</b>}
        <label className="chip cursor-pointer flex items-center gap-2 min-w-0">
          <Camera size={16}/><span className="truncate">{file?.name || 'Change picture'}</span>
          <input type="file" aria-label="Profile picture" accept="image/jpeg,image/png,image/webp"
            onChange={async e => {
              const image = e.target.files?.[0]
              if (!image) return
              e.target.value = ''
              setFile(undefined)
              if (!['image/jpeg','image/png','image/webp'].includes(image.type) || image.size > 2097152) {
                return setStatus('Choose a JPEG, PNG or WebP up to 2 MB.')
              }
              try {
                const bitmap = await createImageBitmap(image)
                bitmap.close()
                setFile(image)
                setStatus('')
              } catch { setStatus('Choose a valid image.') }
            }}/>
        </label>
      </div>
      {account.avatar === 'error' && <Retry/>}
      <label>Display name<input required name="name" maxLength={80} defaultValue={profile.displayName ?? fallback}/></label>
      <label>Bio<textarea aria-label="Bio" name="bio" rows={3} maxLength={500} defaultValue={profile.bio}/></label>
      <h3 className="eyebrow">Notification preferences</h3>
      <label><input type="checkbox" name="badge" defaultChecked={profile.showBadge ?? true}/>Show unread count</label>
      <label><input type="checkbox" name="first" defaultChecked={profile.unreadFirst}/>Show unread first</label>
      <button className="primary"><Check size={17}/>Save profile</button>
    </fieldset>
    <div role="status">{status}</div>
  </form>
}

export function Account() {
  const { user, role, refresh, logout, resetPassword } = useAuth()
  const { account } = useHub()
  const [status, setStatus] = useState('')
  const [editing, setEditing] = useState(false)
  if (!user) return null
  return <>
    <h2>Account</h2>
    <p className="break-all">{user.email}</p>
    <p>{role ?? 'Unable to verify role'}</p>
    <div className="flex gap-2 mb-5">
      <button className="chip" aria-pressed={!editing} onClick={() => setEditing(false)}>Settings</button>
      <button className="chip" aria-pressed={editing} onClick={() => setEditing(true)}>Edit profile</button>
    </div>
    {editing ? account.profile === null ? <Retry/> : !account.profile ? <p role="status">Loading profile…</p> :
      <Editor uid={user.uid} profile={account.profile} fallback={user.email?.split('@')[0] || 'Listener'}/> :
      <div className="grid gap-3">
        {user.email && <button className="chip" onClick={() => resetPassword(user.email!).then(
          () => setStatus('Check your inbox for a password reset link.'),
          () => setStatus('Could not send the reset link. Try again.'))}>Send password reset link</button>}
        <button className="chip" onClick={async () => {
          try { await refresh(); setStatus('Access refreshed.') }
          catch { setStatus('Could not refresh access. Try signing in again.') }
        }}>Refresh access</button>
        <button className="primary" onClick={() => logout().catch(() => setStatus('Could not sign out.'))}>Sign out</button>
        <div role="status">{status}</div>
      </div>}
  </>
}

export function Notifications() {
  const { user } = useAuth()
  const { account: { notices, unread, profile }, open } = useHub()
  const [onlyUnread, filter] = useState(false)
  const [failure, setFailure] = useState(false)
  const [limit, setLimit] = useState(20)
  const items = inboxItems(notices ?? [], onlyUnread, profile?.unreadFirst)
  return <>
    <h2>Notifications</h2>
    {!user ? <p><Link className="text-violet-300" to="/login" onClick={() => open(null)}>Sign in</Link> to see your notifications.</p> :
      notices === null ? <Retry/> : !notices ? <p role="status">Loading notifications…</p> : <>
        <div className="flex gap-2 my-5">
          <button className="chip" aria-pressed={!onlyUnread} onClick={() => filter(false)}>All</button>
          <button className="chip" aria-pressed={onlyUnread} onClick={() => filter(true)}>Unread ({unread})</button>
        </div>
        {failure && <p role="alert">Read status could not be saved. Please try again.</p>}
        {!items.length && <p>{onlyUnread ? 'You’re all caught up.' : 'No notifications yet.'}</p>}
        {items.slice(0,limit).map(n => <article className="notice" key={n.id} data-read={n.read}>
          {n.read ? <MailOpen size={18}/> : <Bell size={18}/>}
          <div>
            <strong>{n.title}</strong>
            <p>{n.message}</p>
            <time className="muted">{n.createdAt?.toDate().toLocaleString()}</time>
            <div className="flex gap-4 mt-2 text-violet-300 text-sm">
              <button onClick={async () => {
                setFailure(false)
                try { await (await import('./data')).setRead(user.uid, n.id, !n.read) }
                catch { setFailure(true) }
              }}>{n.read ? 'Mark unread' : 'Mark read'}</button>
              {n.orderId && <Link to="/orders" onClick={() => open(null)}>Orders</Link>}
            </div>
          </div>
        </article>)}
        {items.length > limit && <button className="chip" onClick={() => setLimit(limit + 20)}>Show more</button>}
      </>}
  </>
}
