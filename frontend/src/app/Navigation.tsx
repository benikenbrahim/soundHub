import { Cover } from '../features/catalog/Cover'
import { useAuth } from '../features/auth/AuthContext'
import { workspaces } from '../features/auth/Access'
import { useEffect, useRef, useState } from 'react'
import { Bell, ChevronDown, Compass, Disc3, Heart, History, LayoutGrid, ListMusic, Menu, Plus, Search, Settings2, X } from 'lucide-react'
import { Link, NavLink, useLocation, useNavigate } from 'react-router-dom'
import { useHub } from './context'

const sections = [
  { label: 'Menu', items: [
    { label: 'Discover', to: '/', Icon: Compass },
    { label: 'Browse', to: '/browse', Icon: Disc3 },
    { label: 'Genres', to: '/genres', Icon: LayoutGrid },
  ] },
  { label: 'Your library', items: [
    { label: 'Liked songs', to: '/liked', Icon: Heart },
    { label: 'Recently played', to: '/recent', Icon: History },
    { label: 'Play queue', to: '/queue', Icon: ListMusic },
  ] },
]

export function Sidebar() {
  const { library, open } = useHub()
  const { role } = useAuth()
  const close = () => open(null)
  return <nav className="sidebar" aria-label="Main navigation">
    <Link className="brand" to="/" onClick={close}><img width="36" src="/soundhub.svg" alt=""/>SoundHub</Link>
    {sections.map(({ label, items }) => <section key={label}>
      <h2>{label}</h2>
      {items.map(({ to, Icon, label }) => <NavLink key={to} to={to} onClick={close}>
        <Icon size={19}/>{label}
      </NavLink>)}
    </section>)}
    {role && <section>
      <h2>{role}</h2>
      {workspaces.filter(page => page.roles.includes(role)).map(({ path, title, Icon }) =>
        <NavLink key={path} to={path} onClick={close}><Icon size={19}/>{title}</NavLink>)}
    </section>}
    <section className="playlists">
      <h2 className="flex justify-between items-center">Playlists
        <button aria-label="New playlist" className="icon" onClick={() => open('create')}><Plus size={17}/></button>
      </h2>
      {library.lists.map((list, i) => <NavLink key={i} to={'/playlist/' + i} onClick={close}>
        <Cover id={list.ids[0]} className="size-8 rounded-md object-cover"/>
        <span className="truncate">{list.name}</span>
      </NavLink>)}
    </section>
    <button className="settings" onClick={() => open('settings')}><Settings2 size={19}/>Settings</button>
  </nav>
}

export function Header() {
  const { open, account } = useHub()
  const { user, loading } = useAuth()
  const navigate = useNavigate()
  const { pathname, search } = useLocation()
  const input = useRef<HTMLInputElement>(null)
  const urlQuery = new URLSearchParams(search).get('q') || ''
  const [query, setQuery] = useState(urlQuery)
  const timer = useRef<number | undefined>(undefined)

  useEffect(() => {
    setQuery(urlQuery)
    return () => window.clearTimeout(timer.current)
  }, [pathname, urlQuery])

  function searchMusic(value: string) {
    setQuery(value)
    window.clearTimeout(timer.current)
    if (!value) {
      navigate('/', { replace: pathname === '/search' })
      return
    }
    timer.current = window.setTimeout(() => {
      navigate('/search?q=' + encodeURIComponent(value), { replace: pathname === '/search' })
    }, 180)
  }

  useEffect(() => {
    function shortcut(e: KeyboardEvent) {
      if ((e.metaKey || e.ctrlKey) && e.key.toLowerCase() === 'k') {
        e.preventDefault()
        input.current?.focus()
      }
    }
    window.addEventListener('keydown', shortcut)
    return () => window.removeEventListener('keydown', shortcut)
  }, [])
  return <header>
    <button className="icon menu-button" aria-label="Open navigation" onClick={() => open('menu')}><Menu/></button>
    <label className="search">
      <Search size={19}/>
      <input ref={input} type="text" placeholder="Search tracks or artists" aria-label="Search music"
        value={query} onKeyDown={e => {
          if (e.key === 'Escape') { searchMusic(''); input.current?.blur() }
        }}
        onChange={e => searchMusic(e.target.value)}/>
      {query ? <button aria-label="Clear search" onClick={() => searchMusic('')}><X size={17}/></button> : <kbd>Ctrl K</kbd>}
    </label>
    <div className="header-tools flex items-center">
      <button className="icon bell" aria-label="Notifications" onClick={() => open('notifications')}><Bell size={20}/>
        {account.unread > 0 && account.profile?.showBadge !== false && <span className="badge" aria-live="polite">{account.unread}</span>}
      </button>
      {user ? <button className="profile flex items-center gap-3" aria-label="Profile" onClick={() => open('account')}>
        {account.avatar && account.avatar !== 'error' ? <img className="avatar object-cover" alt="" src={account.avatar}/> :
          <b className="avatar">{(account.profile?.displayName ?? user.email)?.[0]?.toUpperCase() ?? '♪'}</b>}
        <span className="max-w-32 truncate">{account.profile?.displayName ?? user.email?.split('@')[0]}</span><ChevronDown size={16}/>
      </button> : !loading && <Link className="chip sign-in" to="/login">Sign in</Link>}
    </div>
  </header>
}
