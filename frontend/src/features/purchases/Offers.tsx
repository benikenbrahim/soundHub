import { Headphones, LockKeyhole } from 'lucide-react'
import { Link, useNavigate } from 'react-router-dom'
import { useHub } from '../../app/context'
import { ApiError } from '../../shared/api'
import { Cover } from '../catalog/Cover'
import type { Track } from '../catalog/api'
import { active, stateOf } from './status'

export function Offers({ track }: { track: Track }) {
  const { open, purchases } = useHub()
  if (!purchases.allowed) return <p className="muted mt-5">Sign in as a listener to purchase access.</p>
  const { history, items } = purchases
  if (history.isPending) return <p role="status">Checking access…</p>
  if (history.isError) return <button className="chip mt-4" onClick={() => history.refetch()}>Retry access check</button>
  const matching = items.filter(item => item.order.trackId === track.id)
  if (matching.some(active)) return <Link className="chip inline-block mt-5" to="/licenses">Full access · View license</Link>
  const pending = matching.find(item => item.order.status !== 'CANCELLED')
  if (pending) return <Link className="chip inline-block mt-5" to="/orders">{stateOf(pending).detail} · View order</Link>

  // All retries of the same checkout share a key, including across tabs and reloads.
  const checkoutKey = matching[0]?.order.id ?? track.id
  return <section className="offers">
    <h2>Choose access</h2>
    <button className="offer personal" onClick={() => {
      purchases.checkout.reset()
      open({ checkout: track, checkoutKey })
    }} disabled={purchases.checkout.isPending}>
      <Headphones size={21}/><span>Personal access<small>Full playback for your account</small></span>
      <strong>Checkout</strong>
    </button>
    <h3>Commercial licenses</h3>
    <div className="tiers">
      {['Standard', 'Premium', 'Exclusive'].map(tier =>
        <button key={tier} disabled className="offer"><LockKeyhole size={16}/>
          <span>{tier}<small>Unavailable</small></span>
        </button>)}
    </div>
  </section>
}

export function Checkout({ track, checkoutKey }: { track: Track; checkoutKey: string }) {
  const { purchases, open } = useHub()
  const navigate = useNavigate()
  const { checkout, items, history } = purchases
  const unavailable = items.some(item => item.order.trackId === track.id && item.order.status !== 'CANCELLED')
  const blocked = unavailable || !purchases.allowed || history.isError || history.isPending
  const error = checkout.error
  const rejected = error instanceof ApiError && [400, 403, 404, 409].includes(error.status)
  return <>
    <h2>Checkout</h2>
    <div className="flex items-center gap-3 my-5">
      <Cover className="size-14 object-cover rounded-lg" id={track.id}/>
      <div className="min-w-0"><strong className="block truncate">{track.title}</strong>
        <span className="muted block truncate">{track.artist}</span></div>
    </div>
    <strong>Personal access</strong>
    <p>Full playback on this account. Commercial rights are excluded.</p>
    <strong>Simulated payment</strong>
    <p>No money will be charged. Payment and license issuance begin when you confirm.</p>
    {blocked && <p role="alert">Checkout unavailable. Check your purchases.</p>}
    {error && <p role="alert">{rejected ? 'This offer is unavailable.' : 'Could not confirm the result. Check your purchases before retrying.'}</p>}
    <button className="primary w-full" disabled={blocked || checkout.isPending || rejected}
      onClick={() => checkout.mutate({ trackId: track.id, checkoutKey }, { onSuccess: () => {
        open(null)
        navigate('/orders')
      } })}>{checkout.isPending ? 'Submitting…' : 'Confirm simulated payment'}</button>
    <button className="chip mt-3 w-full" onClick={() => open(null)}>Back</button>
  </>
}
