import { createContext, useContext, useEffect, useState, type ReactNode } from 'react'
import { useQueryClient } from '@tanstack/react-query'
import {
  createUserWithEmailAndPassword, onIdTokenChanged, sendPasswordResetEmail,
  signInWithEmailAndPassword, signOut, type User,
} from 'firebase/auth'
import { auth } from '../../shared/firebase'

export type Role = 'LISTENER' | 'ARTIST' | 'ADMIN'

interface Session {
  user: User | null
  role: Role | null
  loading: boolean
}

function firebaseAuth() {
  if (!auth) throw new Error('Firebase is not configured')
  return auth
}

const actions = {
  login: (email: string, password: string) => signInWithEmailAndPassword(firebaseAuth(), email, password),
  register: (email: string, password: string) => createUserWithEmailAndPassword(firebaseAuth(), email, password),
  resetPassword: (email: string) => sendPasswordResetEmail(firebaseAuth(), email),
  logout: () => signOut(firebaseAuth()),
  refresh: () => firebaseAuth().currentUser?.getIdToken(true),
}

const AuthContext = createContext<(Session & typeof actions) | null>(null)

export function useAuth() {
  const session = useContext(AuthContext)
  if (!session) throw new Error('Missing AuthProvider')
  return session
}

const guest: Session = { user: null, role: null, loading: false }

export function AuthProvider({ children }: { children: ReactNode }) {
  const [session, setSession] = useState({ ...guest, loading: !!auth })
  const queries = useQueryClient()

  useEffect(() => {
    if (!auth) return
    let version = 0
    const unsubscribe = onIdTokenChanged(auth, async user => {
      const current = ++version
      if (!user) {
        queries.clear()
        setSession(guest)
        return
      }
      let role: Role | null = null
      try {
        // Match the gateway. Only accounts without a role claim default to listener.
        const { claims } = await user.getIdTokenResult()
        const value = claims.role === undefined ? 'LISTENER' : claims.role
        if (value === 'LISTENER' || value === 'ARTIST' || value === 'ADMIN') role = value
      } catch {
        // Keep protected routes closed if claims cannot be read.
      }
      if (current === version) setSession({ user, role, loading: false })
    })
    return () => { version++; unsubscribe() }
  }, [queries])

  return <AuthContext.Provider value={{ ...session, ...actions }}>{children}</AuthContext.Provider>
}
