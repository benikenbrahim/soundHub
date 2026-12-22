import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { trackQuery, type Track } from '../catalog/api'
import { Cover } from '../catalog/Cover'
import { transition, type Transition } from '../studio/api'

function Review({ uid, id, close }: { uid: string; id: string; close: () => void }) {
  const client = useQueryClient()
  // Keep unpublished metadata out of the listener cache, including after role changes.
  const options = { ...trackQuery(uid, id), queryKey: ['admin-review', uid, id], gcTime: 0 }
  const { data: track, isError } = useQuery({ ...options, retry: false, staleTime: 0 })
  const [action, setAction] = useState<Transition>()
  const update = useMutation({
    mutationFn: (next: Transition) => transition(id, next),
    onSuccess: result => client.setQueryData(options.queryKey, result),
    onSettled: async () => {
      setAction(undefined)
      await Promise.all(['admin-catalog', 'admin-review', 'track', 'discover', 'catalog', 'studio', 'cover'].map(key =>
        client.invalidateQueries({ queryKey: [key, uid] })))
    },
  })
  return <div className="my-4 rounded-xl bg-violet-300/5 p-4 break-words">
    <button className="float-right ml-2 text-violet-300" disabled={update.isPending} onClick={close}>Close review</button>
    {isError ? <p role="alert">Unable to load this track. Check the ID and try again.</p> : !track ?
      <p role="status">Loading track…</p> : <>
        <strong>{track.title}</strong> · {track.status}
        <p className="muted">{track.artist} · {track.classification}</p>
        <p className="muted break-all">{track.id}</p>
        {track.description && <p className="my-3">{track.description}</p>}
        {update.isError && <p role="alert">Change unsuccessful. Check the current status before retrying.</p>}
        {update.isSuccess && <p role="status">Status saved · {update.data.status}</p>}
        {track.status !== 'ARCHIVED' && <fieldset className="flex flex-wrap items-center gap-2 mt-4" disabled={update.isPending}>
          {action ? <>
            <p className="w-full">Confirm {action} for “{track.title}”? {action === 'archive' && 'This is permanent.'}</p>
            <button className="primary" onClick={() => update.mutate(action)}>Confirm {action}</button>
            <button className="chip" onClick={() => setAction(undefined)}>Cancel</button>
          </> : <>
            {track.status === 'PUBLISHED' ?
              <button className="chip" onClick={() => setAction('unpublish')}>Unpublish</button> :
              <button className="chip" onClick={() => setAction('publish')}>Publish</button>}
            <button className="chip text-rose-300" onClick={() => setAction('archive')}>Archive</button>
          </>}
        </fieldset>}
      </>}
  </div>
}

export function Moderation({ uid, tracks, loaded }: { uid: string; tracks: Track[]; loaded: boolean }) {
  const [term, setTerm] = useState('')
  const [id, setId] = useState('')
  const [limit, setLimit] = useState(5)
  const search = term.trim().toLowerCase()
  const lookup = /^[a-f\d]{8}(-[a-f\d]{4}){3}-[a-f\d]{12}$/.test(search)
  const matches = tracks.filter(t => [t.title, t.artist, t.id].some(s => s?.toLowerCase().includes(search)))
  return <section className="admin-panel">
    <h2>Track moderation</h2>
    <p className="muted">Search published tracks or enter a track ID to review any status.</p>
    {id ? <Review key={id} uid={uid} id={id} close={() => setId('')}/> : <>
      <input className="my-4 w-full" type="search" aria-label="Find a track" placeholder="Title, artist or track ID"
        value={term} onChange={e => { setTerm(e.target.value); setLimit(5) }}/>
      {lookup ? <button className="chip" onClick={() => setId(search)}>Review by ID</button> :
        <>
          {loaded && !matches.length && <p className="muted">No matching published tracks.</p>}
          {matches.slice(0, limit).map(t => <div className="admin-track" key={t.id}>
            <Cover id={t.id} className="size-11 rounded-lg object-cover"/>
            <div className="min-w-0 grow">
              <p className="truncate">{t.title}</p>
              <p className="muted truncate">{t.artist || 'Uncredited'} · {t.classification}</p>
            </div>
            <button className="chip" aria-label={'Review ' + t.title} onClick={() => setId(t.id)}>Review</button>
          </div>)}
          {matches.length > limit && <button className="mt-4 text-violet-300" onClick={() => setLimit(limit + 5)}>Show more</button>}
        </>}
    </>}
  </section>
}
