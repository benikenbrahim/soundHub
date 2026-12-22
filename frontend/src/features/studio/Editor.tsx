import { useEffect, useRef, useState, type FormEvent } from 'react'
import { ArrowLeft, Image, Music2, UploadCloud } from 'lucide-react'
import { uploadMedia } from '../../shared/api'
import { Cover } from '../catalog/Cover'
import { save, tiers, transition, type Pricing, type Release, type Transition } from './api'

interface Props {
  release?: Release
  created: (id: string) => void
  back: () => void
  refresh: () => Promise<void>
}

const labels = { standard: 'Standard', premium: 'Premium', exclusive: 'Exclusive' }
const fileTypes = { audio: 'audio/mpeg,audio/wav,audio/x-wav', cover: 'image/png,image/jpeg' }
type Kind = keyof typeof fileTypes

function Commercial({ initial }: { initial?: Pricing | null }) {
  return <>
    <h3>Commercial licenses</h3>
    <p className="muted">Private planning only. Prices, inventory and planned availability do not activate sales or grant commercial rights.</p>
    {tiers.map(tier => {
      const offer = initial?.[tier]
      const name = labels[tier]
      return <div className="tier-settings" key={tier}>
        <label className="tier-name">{name}
          <span><input name={tier + 'Available'} type="checkbox" defaultChecked={offer?.available}/> Planned</span>
        </label>
        <label>Price<input aria-label={name + ' price'} name={tier + 'Price'} type="number"
          min="0.01" max="999999999.99" step="0.01" placeholder="—" defaultValue={offer?.price}/></label>
        <label>Inventory<input aria-label={name + ' inventory'} name={tier + 'Stock'} type="number"
          min="1" step="1" max="2147483647" readOnly={tier === 'exclusive'}
          defaultValue={tier === 'exclusive' ? 1 : offer?.inventory} placeholder="—"/></label>
      </div>
    })}
    <p className="muted">Exclusive inventory is fixed at one. Commercial checkout is unavailable.</p>
  </>
}

function readPricing(data: FormData, paid: boolean): Pricing {
  const pricing: Pricing = {
    currency: String(data.get('currency')), listening: paid && data.get('listening') ? Number(data.get('listening')) : null,
    standard: null, premium: null, exclusive: null,
  }
  for (const tier of tiers) {
    const available = data.has(tier + 'Available')
    const price = Number(data.get(tier + 'Price'))
    const inventory = Number(data.get(tier + 'Stock'))
    if (!available && !price && (!inventory || tier === 'exclusive')) continue
    if (!price || !inventory) throw new Error('Enter both price and inventory for ' + labels[tier] + '.')
    pricing[tier] = { price, inventory, available }
  }
  return pricing
}

export function Editor({ release, created, back, refresh }: Props) {
  const track = release?.track
  const archived = track?.status === 'ARCHIVED'
  const published = track?.status === 'PUBLISHED'
  const [paid, setPaid] = useState(track?.classification === 'PREMIUM')
  const [dirty, setDirty] = useState(!track)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const [notice, setNotice] = useState('')
  const [archive, setArchive] = useState(false)
  const [progress, setProgress] = useState<{ kind: Kind; value: number }>()
  const [art, setArt] = useState<File>()
  const [url, setUrl] = useState('')
  const upload = useRef<AbortController | null>(null)
  useEffect(() => () => upload.current?.abort(), [])
  useEffect(() => {
    if (!art) return
    const src = URL.createObjectURL(art)
    setUrl(src)
    return () => URL.revokeObjectURL(src)
  }, [art])

  async function run(action: () => Promise<void>) {
    setError('')
    setNotice('')
    setBusy(true)
    try { await action() }
    catch (e) { setError(e instanceof Error ? e.message : 'Please try again.') }
    finally { setBusy(false); setProgress(undefined) }
  }

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const data = new FormData(event.currentTarget)
    const text = (name: string) => String(data.get(name) ?? '').trim()
    run(async () => {
      const saved = await save(track?.id, {
        title: text('title'), artist: text('artist') || null, genre: text('genre') || null,
        description: text('description') || null, classification: paid ? 'PREMIUM' : 'FREE',
      }, readPricing(data, paid))
      await refresh()
      if (!track) created(saved.id)
      else { setDirty(false); setNotice('Changes saved.') }
    })
  }

  function change(action: Transition) {
    if (!track) return
    run(async () => {
      const result = await transition(track.id, action)
      await refresh()
      setNotice('Track status updated to ' + result.status.toLowerCase() + '.')
      setArchive(false)
    })
  }

  function send(kind: Kind, file?: File) {
    if (!track || !file || busy) return
    run(async () => {
      const limit = kind === 'audio' ? 25 : 5
      if (!fileTypes[kind].split(',').includes(file.type)) throw new Error('Unsupported ' + kind + ' format.')
      if (!file.size || file.size > limit * 1024 * 1024) throw new Error('Choose a nonempty file up to ' + limit + ' MB.')
      upload.current = new AbortController()
      setProgress({ kind, value: 0 })
      await uploadMedia(track.id, kind, file, upload.current.signal, value => setProgress({ kind, value }))
      if (kind === 'cover') setArt(file)
      await refresh()
      setNotice(kind === 'cover' ? 'Cover uploaded.' : 'Audio uploaded.')
    })
  }

  return <section className="studio">
    <button className="muted inline-flex gap-2 items-center" disabled={busy} onClick={back}><ArrowLeft size={16}/>All tracks</button>
    <div className="studio-top"><h1>{archived ? 'Archived track' : track ? 'Manage track' : 'New track'}</h1>
      <span className="purchase-status" data-status={track?.status}>{track?.status ?? 'DRAFT'}</span>
    </div>
    <div className="studio-editor">
      <form className="studio-box" onSubmit={submit} id="track-form" onChange={() => setDirty(true)}>
        <fieldset disabled={busy || archived}>
          <h2>Track details</h2>
          <label>Title<input name="title" required maxLength={200} defaultValue={track?.title}/></label>
          <div className="studio-pair">
            <label>Artist<input name="artist" maxLength={200} required={published} defaultValue={track?.artist ?? ''}/></label>
            <label>Genre<input name="genre" maxLength={100} required={published} defaultValue={track?.genre ?? ''}/></label>
          </div>
          <label>Description<textarea name="description" rows={3} maxLength={2000} defaultValue={track?.description ?? ''}/></label>
          <h3>Listening access</h3>
          <div className="studio-pair">
            <label>Access<select aria-label="Access" value={paid ? 'PREMIUM' : 'FREE'} onChange={e => setPaid(e.target.value === 'PREMIUM')}>
              <option value="FREE">Free listening</option><option value="PREMIUM">Paid listening</option>
            </select></label>
            <label>Currency<select aria-label="Currency" name="currency" defaultValue={release?.pricing?.currency ?? 'USD'}>
              {['USD', 'EUR', 'GBP', 'MAD', 'CAD'].map(code => <option key={code}>{code}</option>)}
            </select></label>
          </div>
          {paid && <label>Planned listening price<input name="listening" type="number" step=".01" min=".01"
            placeholder="Optional" defaultValue={release?.pricing?.listening ?? ''}/></label>}
          <p className="muted">Listening access is live when published. Personal checkout uses simulated payments without an amount.</p>
          <Commercial initial={release?.pricing}/>
        </fieldset>
        {!archived && <button className="primary w-full mt-6" disabled={busy || !dirty}>{track ? 'Save changes' : 'Create draft'}</button>}
      </form>
      <div className="studio-side">
        <section className="studio-box">
          <h2>Media</h2>
          {url ? <img className="studio-art" alt="Uploaded cover" src={url}/> : published && release?.cover ?
            <Cover id={track?.id} className="studio-art"/> : <div className="studio-placeholder">
              <UploadCloud size={29}/>{release?.cover ? 'Cover saved' : 'Cover artwork'}
            </div>}
          {!track ? <p className="muted">Create a draft to upload artwork and audio.</p> :
            (['cover', 'audio'] as const).map(kind => {
              const Icon = kind === 'cover' ? Image : Music2
              return <div key={kind} className="media-slot">
                <Icon size={18}/><span>{kind === 'audio' ? 'Audio' : 'Cover'} · {release?.[kind] ? 'Uploaded' : 'Missing'}
                  <small>{kind === 'audio' ? 'MP3 or WAV · 25 MB' : 'PNG or JPEG · 5 MB'}</small></span>
                {track.status === 'DRAFT' && <label className="chip">{release?.[kind] ? 'Replace' : 'Upload'}
                  <input type="file" disabled={busy} aria-label={'Upload ' + kind} accept={fileTypes[kind]}
                    onChange={e => { send(kind, e.target.files?.[0]); e.target.value = '' }}/>
                </label>}
              </div>
            })}
          {progress && <div className="mt-4" role="status">
            {progress.value === 100 ? 'Saving to Storage…' : 'Uploading ' + progress.kind + ' · ' + progress.value + '%'}
            <progress className="w-full" max="100" value={progress.value}/>
            <button className="chip" onClick={() => upload.current?.abort()}>Cancel upload</button>
          </div>}
        </section>
        {track && <section className="studio-box">
          <h2>Publication</h2>
          <p className="muted">Moderation status unavailable.</p>
          {archived ? <p>Archived releases are read-only.</p> : <>
            <p className="muted">{dirty ? 'Save your edits before changing publication.' : published ? 'Unpublish to replace the media.' :
              !track.artist || !track.genre ? 'Add artist and genre to publish.' : 'Publishing lists this track in the catalog.'}</p>
            <button disabled={busy || dirty || (!published && (!track.artist || !track.genre))} className="primary w-full"
              onClick={() => change(published ? 'unpublish' : 'publish')}>{published ? 'Unpublish' : 'Publish'}</button>
            {archive ? <div className="mt-4"><p>Archiving is permanent. Continue?</p>
              <button className="chip" disabled={busy} onClick={() => change('archive')}>Confirm archive</button>
              <button className="chip" onClick={() => setArchive(false)}>Keep track</button></div> :
              <button className="chip w-full mt-3" disabled={busy || dirty} onClick={() => setArchive(true)}>Archive track</button>}
          </>}
        </section>}
      </div>
    </div>
    {(error || notice) && <div className="studio-message" role={error ? 'alert' : 'status'}><span>{error || notice}</span>
      <button onClick={() => { setNotice(''); setError('') }}>Dismiss</button></div>}
  </section>
}
