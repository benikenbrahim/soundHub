import { useMemo, useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Disc3, Headphones, Mic2, RefreshCw, Sparkles } from 'lucide-react'
import { Bar, BarChart, CartesianGrid, Pie, PieChart, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts'
import { pageSize, publishedTracks, type Track } from '../catalog/api'
import { summarize } from './summary'
import { Moderation } from './Moderation'
import './admin.css'

// Catalog exposes pages without totals. Only replace the snapshot after every page succeeds.
async function snapshot(signal: AbortSignal) {
  const tracks = new Map<string, Track>()
  for (let page = 0; ; page++) {
    const batch = await publishedTracks({}, page, signal)
    for (const track of batch) {
      if (tracks.has(track.id)) throw new Error('Catalog changed during refresh')
      tracks.set(track.id, track)
    }
    if (batch.length < pageSize) return [...tracks.values()]
  }
}

const violet = '#bb9aff'
const mint = '#62dfbf'
const tooltip = { background: '#1c1b26', border: '1px solid #383648', borderRadius: 12 }

function Overview({ data, daily }: { data: ReturnType<typeof summarize>; daily: boolean }) {
  const { visible, free, premium, credits, timeline } = data
  const cards = [
    { label: 'Published tracks', count: visible.length, Icon: Disc3, color: violet },
    { label: 'Free tracks', count: free, Icon: Headphones, color: mint },
    { label: 'Premium tracks', count: premium, Icon: Sparkles, color: '#ffc575' },
    { label: 'Artist names', count: credits.length, Icon: Mic2, color: '#89baff' },
  ]
  const mix = [{ name: 'Free', value: free, fill: mint }, { name: 'Premium', value: premium, fill: violet }]
  return <>
    <dl className="metrics">
      {cards.map(({ label, count, Icon, color }) => <div className="admin-panel" key={label}>
        <dt><Icon size={19} color={color}/>{label}</dt><dd>{count.toLocaleString()}</dd>
      </div>)}
    </dl>
    {!visible.length ? <p className="admin-panel" role="status">No published tracks in this period.</p> :
      <div className="admin-charts">
        <section className="admin-panel">
          <h2>Published catalog</h2>
          <p className="muted">By creation {daily ? 'day' : 'month with releases'} · UTC</p>
          <ResponsiveContainer width="100%" height={205}>
            <BarChart data={timeline} margin={{ top: 22, right: 10 }}>
              <CartesianGrid vertical={false} stroke="#282830" strokeDasharray="4 5"/>
              <XAxis dataKey="date" tickFormatter={date => daily ? date.slice(5) : date} minTickGap={20}
                tickLine={false} axisLine={false} stroke="#aaa9ba" fontSize={11}/>
              <YAxis allowDecimals={false} width={32} tickLine={false} axisLine={false} stroke="#aaa9ba" fontSize={11}/>
              <Tooltip contentStyle={tooltip} cursor={{ fill: '#ffffff08' }}/>
              <Bar dataKey="count" name="Tracks" fill={violet} radius={[6,6,0,0]} maxBarSize={52}/>
            </BarChart>
          </ResponsiveContainer>
        </section>
        <section className="admin-panel">
          <h2>Listening access</h2>
          <div className="admin-ring">
            <ResponsiveContainer width="100%" height={168}>
              <PieChart>
                <Pie data={mix} dataKey="value" innerRadius={56} outerRadius={74} stroke="#121217"/>
                <Tooltip contentStyle={tooltip} itemStyle={{ color: 'white' }}/>
              </PieChart>
            </ResponsiveContainer>
            <strong>{Math.round(100 * premium / visible.length)}%<small>Premium</small></strong>
          </div>
          <div className="flex justify-evenly text-sm">{mix.map(m =>
            <span key={m.name} style={{ color: m.fill }}>{m.name} · {m.value}</span>)}</div>
        </section>
      </div>}
  </>
}

export default function AdminDashboard({ uid }: { uid: string }) {
  const [days, setDays] = useState(0)
  const catalog = useQuery({
    queryKey: ['admin-catalog', uid], queryFn: ({ signal }) => snapshot(signal),
    refetchInterval: 60000, staleTime: 0, retry: 1,
  })
  const { data, dataUpdatedAt } = catalog
  const summary = useMemo(() => summarize(data ?? [], days, dataUpdatedAt), [data, days, dataUpdatedAt])
  return <div className="admin">
    <div className="flex items-center justify-between gap-4 flex-wrap">
      <div><p className="eyebrow">Catalog overview</p><h1>Administration</h1></div>
      <div className="flex gap-2 flex-wrap">
        <select aria-label="Creation date" value={days} onChange={e => setDays(Number(e.target.value))}>
          <option value={0}>All dates</option>
          {[7,30,90].map(n => <option key={n} value={n}>Last {n} days</option>)}
        </select>
        <button className="primary" disabled={catalog.isFetching} onClick={() => catalog.refetch()}>
          <RefreshCw size={16} className={catalog.isFetching ? 'animate-spin' : ''}/>Refresh
        </button>
      </div>
    </div>
    {catalog.isPending && <p role="status">Loading published tracks…</p>}
    {catalog.isError && <p role="alert">{data ? 'Refresh failed. Showing the last complete catalog.' :
      'Could not load the catalog.'} Select Refresh to retry.</p>}
    {data && <>
      <p className="muted" role="status">Created in the selected period (UTC) · Checked {new Date(dataUpdatedAt).toLocaleString()} ·
        {catalog.isFetching ? ' Refreshing…' : ' Updates every minute. Recent changes may take a moment.'}</p>
      <Overview data={summary} daily={days > 0}/>
    </>}
    <div className="admin-charts">
      <Moderation tracks={summary.visible} uid={uid} loaded={!!data}/>
      <section className="admin-panel">
        <h2>Artist credits</h2><p className="muted">Top names by published tracks</p>
        {data && !summary.credits.length && <p className="muted mt-5">No artist credits in this period.</p>}
        {summary.credits.slice(0, 5).map(([artist, count]) => <div className="mt-5" key={artist}>
          <div className="flex justify-between gap-3 text-sm"><span className="truncate">{artist}</span>{count}</div>
          <div className="mt-2 h-1.5 rounded bg-white/10"><div className="h-full rounded bg-violet-300"
            style={{ width: 100 * count / summary.visible.length + '%' }}/></div>
        </div>)}
      </section>
    </div>
    <section className="admin-panel">
      <h2>Service availability</h2>
      <p className="muted mt-2">Business reports unavailable. Analytics has no read models for revenue trends, orders,
        license distribution, top sellers or artist sales.</p>
      <p className="muted mt-2">User management is unavailable in the dashboard. Operators can assign roles with the Firebase roles CLI.</p>
    </section>
  </div>
}
