import { useState, useEffect, type CSSProperties } from 'react'
import { Heart, ListMusic, Maximize2, Pause, Play, Repeat1, Repeat, Shuffle, SkipBack, SkipForward, Volume2, VolumeX } from 'lucide-react'
import { NavLink } from 'react-router-dom'
import { useHub } from '../../app/context'
import { Cover } from '../catalog/Cover'

function clock(seconds: number) {
  return Math.floor(seconds / 60) + ':' + String(Math.floor(seconds % 60)).padStart(2, '0')
}

export function Like({ id }: { id: string }) {
  const { library } = useHub()
  const liked = library.liked.includes(id)
  return <button className="icon like" aria-label={liked ? 'Unlike track' : 'Like track'}
    aria-pressed={liked} onClick={() => library.like(id)}>
    <Heart size={20} fill={liked ? 'currentColor' : 'none'} />
  </button>
}

function progress(value: number): CSSProperties {
  return { backgroundSize: value * 100 + '% 100%' }
}

export function Player() {
  const { player: p, open } = useHub()
  const [time, setTime] = useState(0)
  const [duration, setDuration] = useState(0)
  const [volume, setVolume] = useState(.72)
  const [muted, setMuted] = useState(false)
  const audio = p.audioProps.ref
  const { current, playing } = p
  const PlayIcon = playing ? Pause : Play
  useEffect(() => { audio.current!.volume = volume }, [audio, volume])

  return <footer className="player">
    <audio {...p.audioProps} preload="metadata" muted={muted}
      onTimeUpdate={e => setTime(e.currentTarget.currentTime)} onLoadedMetadata={e => setDuration(e.currentTarget.duration)}
      onEmptied={() => { setTime(0); setDuration(0) }} />
    <div className="playing-info flex items-center gap-3 min-w-0">
      <button className="flex items-center gap-3 min-w-0 text-left" disabled={!current} onClick={() => open('nowPlaying')}>
        <Cover className="size-14 rounded-lg object-cover" id={current?.id}/>
        <span className="min-w-0">
          <strong className="block truncate">{current?.title ?? 'SoundHub'}</strong>
          <span role="status" className="muted block truncate">{p.status ?? 'Choose a track'}</span>
        </span>
      </button>
      {current && <Like id={current.id} />}
    </div>
    <fieldset disabled={!current} className="transport min-w-0">
      <div className="flex items-center justify-center gap-5">
        <button className="icon desktop-control" aria-label="Shuffle" aria-pressed={p.shuffle}
          onClick={() => p.setShuffle(!p.shuffle)}><Shuffle size={17} /></button>
        <button className="icon" aria-label="Previous track" onClick={() => p.step(-1)}><SkipBack fill="currentColor" size={19}/></button>
        <button className="play-toggle" aria-label={playing ? 'Pause' : 'Play'} onClick={() => p.toggle()}>
          <PlayIcon size={19} fill="currentColor" />
        </button>
        <button className="icon" aria-label="Next track" onClick={() => p.step()}><SkipForward fill="currentColor" size={19}/></button>
        <button className="icon desktop-control" aria-label="Repeat track" aria-pressed={p.repeat}
          onClick={() => p.setRepeat(!p.repeat)}>{p.repeat ? <Repeat1 size={17}/> : <Repeat size={17}/>}</button>
      </div>
      <div className="timeline flex items-center gap-3">
        <span>{clock(time)}</span>
        <input type="range" disabled={!duration} aria-label="Seek" min="0" max={duration} step=".1" value={time}
          style={progress(duration ? time/duration : 0)} onChange={e => {
            audio.current!.currentTime = Number(e.target.value)
            setTime(Number(e.target.value))
          }} />
        <span>{clock(duration)}</span>
      </div>
    </fieldset>
    <div className="player-tools flex items-center justify-end gap-4">
      <NavLink className="icon" to="/queue" aria-label="Play queue"><ListMusic size={20}/></NavLink>
      <button className="icon" aria-label={muted ? 'Unmute' : 'Mute'} onClick={() => setMuted(!muted)}>
        {muted || !volume ? <VolumeX size={19}/> : <Volume2 size={19}/>}
      </button>
      <input aria-label="Volume" type="range" min="0" max="1" step=".01" value={muted ? 0 : volume}
        style={progress(muted ? 0 : volume)} onChange={e => {setMuted(false); setVolume(Number(e.target.value))}} />
      <button className="icon" aria-label="Expand player" disabled={!current} onClick={() => open('nowPlaying')}><Maximize2 size={17}/></button>
    </div>
  </footer>
}
