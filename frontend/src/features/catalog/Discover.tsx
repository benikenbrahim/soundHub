import { useState } from 'react'
import { Link } from 'react-router-dom'
import { ChevronLeft, ChevronRight, Ellipsis, ListPlus, Pause, Play, Radio, AudioLines } from 'lucide-react'
import { useQuery } from '@tanstack/react-query'
import { useHub } from '../../app/context'
import { useAuth } from '../auth/AuthContext'
import { Like } from '../player/Player'
import { Cover } from './Cover'
import { publishedTracks, type Track } from './api'

export function CatalogMessage({ children }: { children?: React.ReactNode }) {
  const { user, role } = useAuth()
  return <section className="spotlight">
    <img className="hero-art" src="/art/spotlight.webp" alt=""/>
    <div className="hero-content relative">
      <div className="eyebrow flex items-center gap-2"><Radio size={18}/>SoundHub</div>
      {!user ? <>
        <h1>Discover music</h1>
        <Link className="primary" to="/login">Sign in to listen</Link>
      </> : !role ? <p>Unable to verify your account.</p> : children}
    </div>
  </section>
}

export function PlayActions({ track, items }: { track: Track; items: Track[] }) {
  const { player, open } = useHub()
  const selected = player.current?.id === track.id
  const active = selected && player.playing
  const Icon = active ? Pause : Play
  return <div className="hero-actions flex items-center gap-3">
    <button className="primary" onClick={() => player.toggle(track, items)}>
      <Icon size={17} fill="currentColor"/>{active ? 'Pause' : selected && player.loading ? 'Loading…' : 'Play now'}
    </button>
    <Like id={track.id}/>
    <button className="icon" aria-label="Add track to playlist" onClick={() => open({ add: track })}><ListPlus size={21}/></button>
  </div>
}

function Spotlight({ items }: { items: Track[] }) {
  const [index, setIndex] = useState(0)
  const featured = items.slice(0, 3)
  const track = featured[index] ?? items[0]
  return <section className="spotlight" aria-label="Featured tracks">
    <Cover className="hero-art alternate" id={track.id}/>
    <div className="hero-content relative">
      <div className="eyebrow flex items-center gap-2"><Radio size={18}/>Track spotlight</div>
      <h1 className="truncate" aria-live="polite"><Link to={'/tracks/' + track.id}>{track.title}</Link></h1>
      <div className="metadata flex items-center">
        <span className="truncate">{track.artist || 'Unknown artist'}</span>
        {track.genre && <><i/><span className="truncate">{track.genre}</span></>}<i/>{track.classification === 'FREE' ? 'Free' : 'Premium'}
      </div>
      <PlayActions track={track} items={items}/>
    </div>
    {featured.length > 1 && <>
      <div className="slides flex items-center gap-2">
        {featured.map((song, i) => <button className="dot" key={song.id} aria-label={'Feature ' + song.title}
          aria-pressed={track.id === song.id} onClick={() => setIndex(i)}/>)}
      </div>
      <div className="arrows flex gap-2">
        <button aria-label="Previous spotlight" onClick={() => setIndex((index + featured.length - 1) % featured.length)}><ChevronLeft size={19}/></button>
        <button aria-label="Next spotlight" onClick={() => setIndex((index + 1) % featured.length)}><ChevronRight size={19}/></button>
      </div>
    </>}
  </section>
}

function SectionTitle({ title, path }: { title: string; path: string }) {
  return <div className="section-title flex items-center justify-between">
    <h2>{title}</h2><Link to={path}>View all <ChevronRight size={15}/></Link>
  </div>
}

export function Covers({ items }: { items: Track[] }) {
  const { player } = useHub()
  return <div className="covers">
    {items.map(song => {
      const active = player.playing && song.id === player.current?.id
      const Icon = active ? Pause : Play
      return <div className="song text-left min-w-0" key={song.id}>
        <button className="artwork w-full" onClick={() => player.toggle(song, items)}
          aria-label={(active ? 'Pause ' : 'Play ') + song.title}>
          <Cover id={song.id}/>
          <span className={'play-toggle ' + (active ? 'visible' : '')}><Icon fill="currentColor" size={16}/></span>
        </button>
        <Link to={'/tracks/' + song.id}><strong className="block truncate">{song.title}</strong></Link>
        <span className="muted block truncate">{song.artist} · {song.classification === 'FREE' ? 'Free' : 'Premium'}</span>
      </div>
    })}
  </div>
}

export function TrackRows({ items }: { items: Track[] }) {
  const { player, open } = useHub()
  return <div className="rows">
    {items.map((song, i) => {
      const active = player.current?.id === song.id && player.playing
      return <div className="track-row" key={song.id}>
        <div className="row-info">
          <span className="rank">{active ? <AudioLines size={17}/> : String(i + 1).padStart(2, '0')}</span>
          <button aria-label={(active ? 'Pause ' : 'Play ') + song.title} onClick={() => player.toggle(song, items)}>
            <Cover className="size-11 rounded-md object-cover" id={song.id}/>
          </button>
          <Link className="truncate" to={'/tracks/' + song.id}><strong>{song.title}</strong></Link>
          <span className="row-artist truncate">{song.artist}</span>
          <span className="row-genre truncate">{song.genre}</span>
        </div>
        <span className="duration">{song.classification === 'FREE' ? 'Free' : 'Premium'}</span>
        <Like id={song.id}/>
        <button className="icon" aria-label={'Playlist options for ' + song.title} onClick={() => open({ add: song })}><Ellipsis size={20}/></button>
      </div>
    })}
  </div>
}

export function Discover() {
  const { user, role } = useAuth()
  const catalog = useQuery({
    queryKey: ['discover', user?.uid], enabled: !!role,
    queryFn: ({ signal }) => publishedTracks({}, 0, signal),
  })
  if (!role) return <CatalogMessage/>
  if (catalog.isPending) return <CatalogMessage><p role="status">Loading music…</p></CatalogMessage>
  if (catalog.isError || !catalog.data.length) return <CatalogMessage>
    <h2 className="my-5" role="status">{catalog.isError ? 'Catalog unavailable' : 'No published tracks yet'}</h2>
    <button className="primary" onClick={() => catalog.refetch()}>Refresh catalog</button>
  </CatalogMessage>
  return <>
    <Spotlight items={catalog.data}/>
    <section className="recommendations">
      <SectionTitle title="New releases" path="/mix"/>
      <Covers items={catalog.data.slice(0, 5)}/>
    </section>
    <section>
      <SectionTitle title="Explore tracks" path="/browse"/>
      <TrackRows items={catalog.data.slice(0, 5)}/>
    </section>
  </>
}
