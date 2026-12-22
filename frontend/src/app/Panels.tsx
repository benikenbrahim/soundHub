import { Checkout } from '../features/purchases/Offers'
import { Account, Notifications } from '../features/account/Panels'
import { useEffect, useRef, useState } from 'react'
import { Check, Pause, Play, Plus, SkipBack, SkipForward, X } from 'lucide-react'
import { useNavigate } from 'react-router-dom'
import { useQuery } from '@tanstack/react-query'
import { api } from '../shared/api'
import { Cover } from '../features/catalog/Cover'
import type { Track } from '../features/catalog/api'
import { Sidebar } from './Navigation'
import { useHub, type Panel } from './context'

function Settings() {
  const health = useQuery({
    queryKey: ['gateway-health'],
    queryFn: async ({ signal }) => (await api('/actuator/health', { signal })).json() as Promise<{status: string}>,
  })
  return <>
    <h2>Settings</h2>
    <p>Favorites and playlists are local to this browser.</p>
    <div className="flex justify-between items-center gap-4">API Gateway
      <span>{health.isFetching ? 'Checking…' : health.data?.status === 'UP' ? 'Connected' : 'Unavailable'}</span>
    </div>
    <button className="chip mt-4" onClick={() => health.refetch()}>Check connection</button>
  </>
}

function PlaylistEditor({ track }: { track?: Track }) {
  const { open, library } = useHub()
  const id = track?.id
  const [creating, setCreating] = useState(id === undefined)
  const navigate = useNavigate()
  if (!creating && id !== undefined) return <>
    <h2>Add to playlist</h2><p>{track?.title}</p>
    {library.lists.map((list, i) => <button className="playlist-option" key={i}
      aria-pressed={list.ids.includes(id)} onClick={() => library.toggleTrack(i, id)}>
      <Cover className="rounded size-9" id={list.ids[0]}/>
      <span className="flex-1 text-left truncate">{list.name}</span>
      {list.ids.includes(id) ? <Check size={18}/> : <Plus size={18}/>}
    </button>)}
    <button className="chip mt-4" onClick={() => setCreating(true)}>New playlist</button>
  </>
  return <form onSubmit={e => {
    e.preventDefault()
    const name = String(new FormData(e.currentTarget).get('name')).trim()
    if (!name) return
    library.create({ name, ids: id === undefined ? [] : [id] })
    open(null)
    navigate('/playlist/' + library.lists.length)
  }}>
    <h2>New playlist</h2>
    <input name="name" placeholder="Playlist name" aria-label="Playlist name" required maxLength={48} pattern=".*\S.*"/>
    <button className="primary">Create playlist</button>
  </form>
}

function Content({ panel }: { panel: Panel }) {
  const { player: p } = useHub()
  if (typeof panel === 'object') {
    if ('checkout' in panel) return <Checkout track={panel.checkout} checkoutKey={panel.checkoutKey}/>
    return <PlaylistEditor track={panel.add}/>
  }
  switch (panel) {
    case 'menu': return <Sidebar/>
    case 'create': return <PlaylistEditor/>
    case 'settings': return <Settings/>
    case 'account': return <Account/>
    case 'notifications': return <Notifications/>
    case 'nowPlaying': return p.current && <div className="text-center">
      <h2>Now playing</h2>
      <Cover className="mx-auto my-5 w-60 aspect-square object-cover rounded-xl" id={p.current.id}/>
      <strong>{p.current.title}</strong><p>{p.status}</p>
      <div className="flex gap-5 items-center justify-center">
        <button aria-label="Previous track" onClick={() => p.step(-1)}><SkipBack/></button>
        <button className="play-toggle" aria-label={p.playing ? 'Pause' : 'Play'} onClick={() => p.toggle()}>
          {p.playing ? <Pause size={18}/> : <Play size={18}/>}
        </button>
        <button aria-label="Next track" onClick={() => p.step()}><SkipForward/></button>
      </div>
    </div>
  }
}

export function Panels({ panel }: { panel: Panel }) {
  const { open } = useHub()
  const ref = useRef<HTMLDialogElement>(null)
  useEffect(() => {
    const dialog = ref.current!
    dialog.showModal()
    return () => dialog.close()
  }, [])
  return <dialog ref={ref} className={panel === 'menu' ? 'drawer' : ''} aria-label="SoundHub"
    onCancel={() => open(null)} onClick={e => {if (e.target === ref.current) open(null)}}>
    <div className="panel-body">
      <button className="icon close" aria-label="Close" onClick={() => open(null)}><X size={19}/></button>
      <Content panel={panel}/>
    </div>
  </dialog>
}
