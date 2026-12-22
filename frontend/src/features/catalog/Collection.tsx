import { Offers } from '../purchases/Offers'
import { active } from '../purchases/status'
import { Link, useLocation, useParams, useSearchParams } from 'react-router-dom'
import { useQueries, useQuery } from '@tanstack/react-query'
import { useHub } from '../../app/context'
import { useAuth } from '../auth/AuthContext'
import { pageSize, publishedTracks, trackQuery, type Filters } from './api'
import { CatalogMessage, Covers, PlayActions, TrackRows } from './Discover'
import { Cover } from './Cover'

const pages: Record<string, string> = {
  '/liked': 'Liked songs', '/recent': 'Recently played', '/mix': 'New releases',
  '/queue': 'Play queue', '/browse': 'Browse', '/genres': 'Genres', '/search': 'Search',
}

function Browser({ uid, path }: { uid: string; path: string }) {
  const [params, setParams] = useSearchParams()
  const page = Math.max(0, Number.parseInt(params.get('page') || '0') || 0)
  const filters: Filters = {}
  for (const key of ['artist', 'genre', 'classification', 'q'] as const) {
    const value = params.get(key)?.trim()
    if (value) filters[key] = value
  }
  const catalog = useQuery({
    queryKey: ['catalog', uid, filters, page],
    queryFn: ({ signal }) => publishedTracks(filters, page, signal),
  })
  const items = catalog.data ?? []
  return <>
    <form key={params.toString()} className="filters" onSubmit={event => {
      event.preventDefault()
      const next = new URLSearchParams()
      if (filters.q) next.set('q', filters.q)
      new FormData(event.currentTarget).forEach((value, key) => {
        if (String(value).trim()) next.set(key, String(value).trim())
      })
      setParams(next)
    }}>
      <input name="artist" aria-label="Artist" placeholder="Artist" defaultValue={filters.artist}/>
      <input name="genre" aria-label="Genre" placeholder="Genre" defaultValue={filters.genre}/>
      <select name="classification" aria-label="Access" defaultValue={filters.classification}>
        <option value="">All tracks</option><option value="FREE">Free</option><option value="PREMIUM">Premium</option>
      </select>
      <button className="primary">Apply filters</button>
      <button type="button" className="chip" onClick={() => setParams({})}>Clear</button>
    </form>
    {catalog.isPending ? <p role="status">Loading tracks…</p>
      : catalog.isError ? <p role="alert">Couldn’t load tracks. <button className="chip" onClick={() => catalog.refetch()}>Retry</button></p>
      : !items.length ? <p role="status">No matching tracks.</p>
      : path === '/mix' || path === '/genres' ? <Covers items={items}/> : <TrackRows items={items}/>}
    <div className="flex gap-3 mt-6">
      {page > 0 && <button className="chip" onClick={() => setParams({ ...filters, page: String(page - 1) })}>Previous</button>}
      {items.length === pageSize && <button className="chip" onClick={() => setParams({ ...filters, page: String(page + 1) })}>Next</button>}
    </div>
  </>
}

function Saved({ ids, uid }: { ids: string[]; uid: string }) {
  const results = useQueries({ queries: ids.map(id => trackQuery(uid, id)) })
  const items = results.flatMap(result => result.data?.status === 'PUBLISHED' ? [result.data] : [])
  return <>
    {!ids.length && <p className="muted">No tracks yet.</p>}
    {results.some(result => result.isPending) && <p role="status">Loading tracks…</p>}
    {results.some(result => result.isError || (result.data && result.data.status !== 'PUBLISHED')) &&
      <p role="status">Some saved tracks are unavailable.</p>}
    <TrackRows items={items}/>
  </>
}

export function Collection() {
  const { library, player } = useHub()
  const { user, role } = useAuth()
  const path = useLocation().pathname
  const playlist = library.lists[Number(useParams().id)]
  if (!user || !role) return <CatalogMessage/>
  const ids = playlist?.ids ?? (path === '/liked' ? library.liked : path === '/recent' ? library.recent : undefined)
  return <section className="collection">
    <h1 className="break-words">{playlist?.name ?? pages[path] ?? 'Playlist unavailable'}</h1>
    {path === '/queue' ? player.queue.length ? <TrackRows items={player.queue}/> : <p>Choose a track to start your queue.</p>
      : ids ? <Saved ids={ids} uid={user.uid}/>
      : pages[path] && <Browser uid={user.uid} path={path}/>}
  </section>
}

export function TrackDetails() {
  const { purchases } = useHub()
  const { user, role } = useAuth()
  const { id = '' } = useParams()
  const result = useQuery({ ...trackQuery(user?.uid ?? '', id), enabled: !!role })
  if (!role) return <CatalogMessage/>
  if (result.isPending) return <p role="status">Loading track…</p>
  const track = result.data
  if (!track || track.status !== 'PUBLISHED') return <p role="alert">Track unavailable. <Link to="/browse">Browse tracks</Link></p>
  const owned = purchases.items.some(item => active(item) && item.order.trackId === track.id)
  return <section className="collection details">
    <Cover id={track.id} className="rounded-2xl w-full aspect-square object-cover"/>
    <div className="min-w-0 break-words">
      <div className="eyebrow">{track.classification}</div>
      <h1>{track.title}</h1>
      <div className="flex gap-3 flex-wrap">
        {track.artist && <Link className="chip" to={'/browse?artist=' + encodeURIComponent(track.artist)}>{track.artist}</Link>}
        {track.genre && <Link className="chip" to={'/genres?genre=' + encodeURIComponent(track.genre)}>{track.genre}</Link>}
      </div>
      <p className="mt-4 whitespace-pre-wrap">{track.description}</p>
      {track.classification === 'PREMIUM' && !owned && <p className="muted mt-4">30-second preview · Full playback with an active license</p>}
      <PlayActions track={track} items={[track]}/>
      {track.classification === 'PREMIUM' && <Offers track={track} key={track.id}/>}
    </div>
  </section>
}
