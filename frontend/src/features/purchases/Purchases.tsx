import { useState } from 'react'
import { Link } from 'react-router-dom'
import { useQuery } from '@tanstack/react-query'
import { RefreshCw } from 'lucide-react'
import { useHub } from '../../app/context'
import { useAuth } from '../auth/AuthContext'
import { trackQuery } from '../catalog/api'
import { Cover } from '../catalog/Cover'
import { active, stateOf, type Purchase } from './status'

function Receipt({ item, licenses }: { item: Purchase; licenses: boolean }) {
  const { user } = useAuth()
  const { purchases, player } = useHub()
  const [confirm, setConfirm] = useState(false)
  const { order, events, expiresAt } = item
  const track = useQuery(trackQuery(user!.uid, order.trackId)).data
  const state = stateOf(item)
  const issued = active(item)
  const revoked = events.includes('LICENSE_REVOKED')
  const label = licenses ? revoked ? 'Revoked' : issued ? 'Active' : 'Pending' : state.label
  const canCancel = ['ACCEPTED', 'PAID', 'COMPLETED'].includes(order.status)
  const cancel = purchases.cancel
  const playing = player.current?.id === order.trackId && player.playing
  return <article className="receipt">
    <div className="flex gap-3 items-center">
      <Cover className="size-14 rounded-lg object-cover" id={order.trackId}/>
      <div className="min-w-0 flex-1">
        <Link className="block truncate font-semibold" to={'/tracks/' + order.trackId}>{track?.title ?? 'Track ' + order.trackId.slice(0, 8)}</Link>
        <span className="muted">{new Date(order.createdAt).toLocaleString()}</span>
      </div>
      <span className="purchase-status" data-status={label}>{label}</span>
    </div>
    <p>{licenses ? 'Personal access' : state.detail}</p>
    {expiresAt && ['ACCEPTED', 'PAID'].includes(order.status) &&
      <p className="muted">Reservation expires {new Date(expiresAt).toLocaleString()}</p>}
    <div className="muted break-all">Order · {order.id}</div>
    {order.licenseId && <div className="muted break-all">License · {order.licenseId}</div>}
    {confirm && canCancel ? <div className="mt-4">
      <p>Cancel this order? Any issued license will be revoked and successful payment refunded.</p>
      <button className="chip mr-2" disabled={cancel.isPending} onClick={() => cancel.mutate(order.id, {
        onSuccess: () => setConfirm(false),
      })}>Confirm cancellation</button>
      <button className="chip" onClick={() => setConfirm(false)}>Keep order</button>
    </div> : <div className="flex gap-3 flex-wrap mt-4">
      {issued && track?.status === 'PUBLISHED' && <button className="primary" onClick={() => player.toggle(track, [track])}>
        {playing ? 'Pause' : 'Play full track'}
      </button>}
      {canCancel && <button className="chip" onClick={() => { cancel.reset(); setConfirm(true) }}>Cancel order</button>}
      {order.status === 'CANCELLED' && <Link to={'/tracks/' + order.trackId} className="chip">View offers</Link>}
    </div>}
    {cancel.isError && cancel.variables === order.id && <p role="alert">Cancellation could not be confirmed. Refresh your orders.</p>}
  </article>
}

export function Purchases({ licenses }: { licenses: boolean }) {
  const { purchases: { history, items } } = useHub()
  const rows = licenses ? items.filter(item => item.order.licenseId) : items
  return <section className="collection purchases">
    <div className="flex items-center justify-between">
      <h1>{licenses ? 'My licenses' : 'My purchases'}</h1>
      <button className="icon mb-5" aria-label="Refresh purchases" onClick={() => history.refetch()}>
        <RefreshCw size={18} className={history.isFetching ? 'animate-spin' : ''}/>
      </button>
    </div>
    <div className="flex gap-3 mb-6">
      <Link className="chip" aria-current={!licenses ? 'page' : undefined} to="/orders">Order history</Link>
      <Link className="chip" aria-current={licenses ? 'page' : undefined} to="/licenses">Licenses</Link>
    </div>
    {history.isPending ? <p role="status">Loading purchases…</p> : history.isError ?
      <p role="alert">Couldn’t load purchases. <button className="chip" onClick={() => history.refetch()}>Retry</button></p>
      : !rows.length ? <p>No {licenses ? 'licenses' : 'orders'} yet. <Link className="text-violet-300" to="/browse">Browse music</Link></p>
      : <div className="receipt-grid" aria-live="polite">
        {rows.map(item => <Receipt key={item.order.id} item={item} licenses={licenses}/>)}
      </div>}
  </section>
}
