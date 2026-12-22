import { useState } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { useSearchParams } from 'react-router-dom'
import { Disc3, Grid2X2, List, Plus, Radio, Receipt, Search, Wallet } from 'lucide-react'
import { useAuth } from '../auth/AuthContext'
import { Cover } from '../catalog/Cover'
import { releases, sales, type Release, type Sale } from './api'
import { Editor } from './Editor'

const filters = ['All', 'Draft', 'Published', 'Archived']
const date = (value: string) => new Date(value).toLocaleDateString(undefined, { dateStyle: 'medium' })

function Sales({ items, tracks }: { items: Sale[]; tracks: Release[] }) {
  const titles = new Map(tracks.map(({ track }) => [track.id, track.title]))
  return <section className="studio-box">
    <h2>Sales history</h2>
    <p className="muted">Issued personal licenses from simulated purchases. Payments have no recorded amounts.</p>
    {!items.length && <p>No sales yet.</p>}
    {items.map((item, index) => <div className="sale" key={index}>
      <strong className="truncate">{titles.get(item.trackId) ?? item.trackId}</strong>
      <span>{date(item.soldAt)}</span>
      <span className="purchase-status" data-status={item.refundedAt ? 'Refunded' : 'Confirmed'}>
        {item.refundedAt ? 'Refunded · ' + date(item.refundedAt) : 'Issued'}
      </span>
    </div>)}
  </section>
}

export function Studio() {
  const { user } = useAuth()
  const client = useQueryClient()
  const [params, setParams] = useSearchParams()
  const [filter, setFilter] = useState('All')
  const [search, setSearch] = useState('')
  const [grid, setGrid] = useState(true)
  const uid = user!.uid
  const catalog = useQuery({
    queryKey: ['studio', uid], queryFn: ({ signal }) => releases(signal), staleTime: 0,
  })
  const orders = useQuery({
    queryKey: ['sales', uid], queryFn: ({ signal }) => sales(signal), refetchInterval: 60000,
  })
  const tracks = catalog.data ?? []
  const showSales = params.get('view') === 'sales'
  const edit = params.get('edit')
  const selected = tracks.find(item => item.track.id === edit)

  async function refresh() {
    await Promise.all(['studio', 'track', 'catalog', 'discover', 'cover'].map(key =>
      client.invalidateQueries({ queryKey: [key, uid] })))
  }

  if (catalog.isPending) return <p role="status">Loading your releases…</p>
  if (catalog.isError) return <p role="alert">Couldn’t load releases. <button className="chip" onClick={() => catalog.refetch()}>Retry</button></p>
  if (edit && !selected && edit !== 'new') return <p role="alert">Track unavailable. <button className="chip" onClick={() => setParams({})}>Back to tracks</button></p>
  if (edit) return <Editor key={edit} release={selected} refresh={refresh}
    back={() => setParams({})} created={id => setParams({ edit: id }, { replace: true })}/>

  const visible = tracks.filter(({ track }) =>
    (filter === 'All' || filter.toUpperCase() === track.status) &&
    [track.title, track.artist, track.genre].some(value => value?.toLowerCase().includes(search.trim().toLowerCase())))
  const stats = [
    { title: 'Total tracks', value: tracks.length, Icon: Disc3 },
    { title: 'Published', value: tracks.filter(t => t.track.status === 'PUBLISHED').length, Icon: Radio },
    { title: 'Sales after refunds', value: orders.isError ? 'Unavailable' : orders.data?.filter(s => !s.refundedAt).length ?? '…', Icon: Receipt },
    { title: 'Revenue', value: 'Unavailable', Icon: Wallet },
  ]
  return <section className="studio">
    <div className="studio-top">
      <div><div className="eyebrow">Workspace</div><h1>Artist studio</h1></div>
      <button className="primary" onClick={() => setParams({ edit: 'new' })}><Plus size={17}/>New track</button>
    </div>
    <div className="studio-stats">
      {stats.map(({ title, value, Icon }) => <div key={title}>
        <Icon size={19}/><span>{title}</span><strong data-missing={value === "Unavailable" ? true : undefined}>{value}</strong>
      </div>)}
    </div>
    <div className="studio-tabs">
      <button aria-pressed={!showSales} onClick={() => setParams({})}>Tracks</button>
      <button aria-pressed={showSales} onClick={() => setParams({ view: 'sales' })}>Sales history</button>
    </div>
    {showSales ? orders.isError ? <p role="alert">Sales unavailable. <button className="chip" onClick={() => orders.refetch()}>Retry</button></p>
      : orders.data ? <Sales items={orders.data} tracks={tracks}/> : <p role="status">Loading sales…</p>
      : <>
        <div className="studio-tools">
          <label><Search size={16}/><input type="search" aria-label="Search releases" value={search}
            onChange={e => setSearch(e.target.value)} placeholder="Search releases…"/></label>
          <button className="icon" aria-label="Grid view" aria-pressed={grid} onClick={() => setGrid(true)}><Grid2X2 size={19}/></button>
          <button className="icon" aria-label="List view" aria-pressed={!grid} onClick={() => setGrid(false)}><List size={20}/></button>
        </div>
        <div className="flex gap-2 flex-wrap mb-6">{filters.map(f =>
          <button key={f} className="chip" aria-pressed={filter === f} onClick={() => setFilter(f)}>{f}</button>)}</div>
        {!visible.length && <div className="studio-box text-center">
          <Disc3 className="mx-auto text-violet-300 mb-3" size={38}/>
          <h2>{tracks.length ? 'No matching tracks' : 'Create your first release'}</h2>
          {!tracks.length && <p className="muted">Start with a draft, upload your audio and artwork, then publish when ready.</p>}
        </div>}
        <div className={grid ? 'release-grid' : 'release-list'}>
          {visible.map(({ track, cover }) => <button className="release" key={track.id} onClick={() => setParams({ edit: track.id })}>
            {cover && track.status === 'PUBLISHED' ? <Cover id={track.id}/> :
              <span className="disc"><Disc3 size={38}/></span>}
            <span className="min-w-0"><strong className="block truncate">{track.title}</strong>
              <span className="muted block truncate">{track.artist ?? 'No artist credit'}</span></span>
            <span className="release-meta"><span className="purchase-status" data-status={track.status}>{track.status.toLowerCase()}</span>
              {track.classification === 'FREE' ? 'Free' : 'Paid'}</span>
            <time className="muted">{date(track.createdAt)}</time>
          </button>)}
        </div>
      </>}
  </section>
}
