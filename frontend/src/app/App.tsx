import { useAccount } from '../features/account/useAccount'
import { usePurchases } from '../features/purchases/usePurchases'
import { useEffect, useRef, useState } from 'react'
import { Navigate, Route, Routes, useLocation } from 'react-router-dom'
import { AuthPage } from '../features/auth/AuthPage'
import { ProtectedWorkspace, workspaces } from '../features/auth/Access'
import { useAuth } from '../features/auth/AuthContext'
import { Collection, TrackDetails } from '../features/catalog/Collection'
import { Discover } from '../features/catalog/Discover'
import { useLibrary } from '../features/library/useLibrary'
import { Player } from '../features/player/Player'
import { usePlayer } from '../features/player/usePlayer'
import { Hub, type Panel } from './context'
import { Sidebar, Header } from './Navigation'
import { Panels } from './Panels'

export function App() {
  const { user, loading } = useAuth()
  if (loading) return <p className="p-8" role="status">Checking session…</p>
  // A session change releases private media and resets all account-specific state.
  return <SessionShell key={user?.uid ?? 'guest'}/>
}

function SessionShell() {
  const library = useLibrary()
  const account = useAccount()
  const purchases = usePurchases()
  const player = usePlayer(library.remember, purchases.items)
  const [panel, open] = useState<Panel | null>(null)
  const location = useLocation()
  const main = useRef<HTMLElement>(null)
  useEffect(() => { main.current?.scrollTo(0, 0) }, [location.pathname, location.pathname === "/studio" ? location.search : ""])

  return <Hub.Provider value={{ account, library, player, purchases, open }}>
    <div className="shell">
      <aside><Sidebar/></aside>
      <Header/>
      <main ref={main}>
        <div className="content">
          <Routes>
            {(['login', 'register', 'reset'] as const).map(mode =>
              <Route key={mode} path={mode} element={<AuthPage key={mode} mode={mode}/>}/>)}
            {workspaces.map(page =>
              <Route key={page.path} path={page.path} element={<ProtectedWorkspace page={page}/>}/>)}
            <Route path="/tracks/:id" element={<TrackDetails/>}/>
            <Route path="/" element={<Discover/>}/>
            {['browse','genres','liked','recent','mix','queue','playlist/:id','search'].map(path =>
              <Route key={path} path={path} element={<Collection/>}/>)}
            <Route path="*" element={<Navigate to="/" replace/>}/>
          </Routes>
        </div>
      </main>
      <Player/>
      {panel && <Panels panel={panel}/>}
    </div>
  </Hub.Provider>
}
