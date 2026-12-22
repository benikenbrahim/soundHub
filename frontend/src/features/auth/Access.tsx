import { Studio } from '../studio/Studio'
import { Purchases } from '../purchases/Purchases'
import { FileCheck2, Headphones, Mic2, ShieldCheck } from 'lucide-react'
import { Link, Navigate } from 'react-router-dom'
import { useAuth } from './AuthContext'
import { lazy, Suspense } from 'react'

const AdminDashboard = lazy(() => import('../admin/AdminDashboard'))

export const workspaces = [
  { path: '/orders', title: 'My purchases', Icon: Headphones, roles: ['LISTENER', 'ADMIN'],
    description: 'You can purchase published premium tracks and access your orders.' },
  { path: '/licenses', title: 'My licenses', Icon: FileCheck2, roles: ['LISTENER', 'ADMIN'],
    description: 'Your personal licenses.' },
  { path: '/studio', title: 'Artist studio', Icon: Mic2, roles: ['ARTIST'],
    description: 'You can create tracks and manage your releases.' },
  { path: '/admin', title: 'Administration', Icon: ShieldCheck, roles: ['ADMIN'],
    description: 'Review the published catalog and moderate tracks.' },
]

export function ProtectedWorkspace({ page }: { page: typeof workspaces[number] }) {
  const { user, role, loading } = useAuth()
  if (loading) return <p role="status">Checking session…</p>
  if (!user) return <Navigate to="/login" state={{ from: page.path }} replace/>
  const allowed = role && page.roles.includes(role)
  if (allowed && page.path === '/admin') return <Suspense fallback={<p role="status">Loading administration…</p>}>
    <AdminDashboard key={user.uid} uid={user.uid}/>
  </Suspense>
  if (allowed && page.path === '/studio') return <Studio/>
  if (allowed && (page.path === '/orders' || page.path === '/licenses')) {
    return <Purchases licenses={page.path === '/licenses'}/>
  }
  return <section className="auth-card">
    <page.Icon size={32} className="text-violet-300"/>
    <h1>{allowed ? page.title : 'Access denied'}</h1>
    <p>{allowed ? page.description : 'Your account does not have access to this section.'}</p>
    <Link className="inline-block mt-5" to="/">Back to Discover</Link>
  </section>
}

