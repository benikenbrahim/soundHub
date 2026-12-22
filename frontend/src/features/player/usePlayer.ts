import { active, type Purchase } from '../purchases/status'
import { useEffect, useRef, useState } from 'react'
import { ApiError } from '../../shared/api'
import { audioFor, type Track } from '../catalog/api'

export function usePlayer(remember: (id: string) => void, purchases: Purchase[]) {
  const audio = useRef<HTMLAudioElement>(null)
  const pending = useRef<AbortController | null>(null)
  const [queue, setQueue] = useState<Track[]>([])
  const [current, setCurrent] = useState<Track>()
  const [playing, setPlaying] = useState(false)
  const [shuffle, setShuffle] = useState(false)
  const [repeat, setRepeat] = useState(false)
  const [preview, setPreview] = useState(false)
  const [loading, setLoading] = useState(false)
  const [error, setError] = useState('')

  function release(player: HTMLAudioElement) {
    pending.current?.abort()
    player.pause()
    if (player.src) {
      URL.revokeObjectURL(player.src)
      player.removeAttribute('src')
      player.load()
    }
  }

  useEffect(() => {
    const player = audio.current!
    return () => release(player)
  }, [])

  // Drop any stale preview or licensed blob when this track changes entitlement.
  // Catalog rechecks the buyer on the next play, including after revocation.
  const entitled = purchases.some(item => item.order.trackId === current?.id && active(item))
  const previous = useRef({ id: current?.id, entitled })
  useEffect(() => {
    if (current && previous.current.id === current.id && previous.current.entitled !== entitled) {
      release(audio.current!)
      setLoading(false)
      setPreview(false)
      setPlaying(false)
      setError('')
    }
    previous.current = { id: current?.id, entitled }
  }, [current, entitled])

  async function play(track: Track, items: Track[]) {
    const player = audio.current!
    release(player)
    const request = new AbortController()
    pending.current = request
    setQueue(items)
    setCurrent(track)
    setPlaying(false)
    setLoading(true)
    setPreview(false)
    setError('')
    try {
      const media = await audioFor(track, request.signal)
      if (request.signal.aborted) return
      setPreview(media.preview)
      player.src = URL.createObjectURL(media.blob)
      await player.play()
    } catch (e) {
      if (request.signal.aborted) return
      if (e instanceof DOMException && e.name === 'NotAllowedError') return
      setError(e instanceof ApiError && e.status === 403 ? 'Access denied' : 'Audio unavailable · Retry')
    } finally {
      if (!request.signal.aborted) setLoading(false)
    }
  }

  function toggle(track = current, items = queue) {
    if (!track) return
    const player = audio.current!
    if (track.id !== current?.id || error || player.ended || (!loading && !player.src)) return play(track, items)
    if (loading) return
    if (!player.paused) player.pause()
    else player.play().catch(() => setError('Playback failed · Retry'))
  }

  function step(direction = 1) {
    if (!queue.length) return
    const index = queue.findIndex(t => t.id === current?.id)
    const offset = shuffle ? 1 + Math.floor(Math.random() * (queue.length - 1)) : direction
    return play(queue[(index + offset + queue.length) % queue.length], queue)
  }

  const audioProps = {
    ref: audio,
    onPlaying() { setPlaying(true); if (current) remember(current.id) },
    onPause() { setPlaying(false) },
    onEnded() {
      if (repeat && current) play(current, queue)
      else if (queue.length > 1) step()
      else setPlaying(false)
    },
    onError() { setError('Audio unavailable · Retry'); setPlaying(false) },
  }
  const status = error || (loading ? 'Loading audio…' : preview ? 'Preview · up to 30s' : current?.artist)
  return { audioProps, current, queue, playing, shuffle, setShuffle, repeat, setRepeat, toggle, step, status, loading }
}
