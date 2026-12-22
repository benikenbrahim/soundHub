import { workspaces } from './Access'
import { useState, type FormEvent } from 'react'
import { FirebaseError } from 'firebase/app'
import { Link, Navigate, useLocation } from 'react-router-dom'
import { auth } from '../../shared/firebase'
import { useAuth } from './AuthContext'

const titles = { login: 'Sign in', register: 'Create account', reset: 'Reset password' }

function message(error: unknown) {
  if (error instanceof FirebaseError) {
    switch (error.code) {
      case 'auth/invalid-email': return 'Enter a valid email address.'
      case 'auth/user-not-found':
      case 'auth/invalid-credential':
      case 'auth/wrong-password': return 'Check your email and password.'
      case 'auth/email-already-in-use': return 'Try signing in or resetting your password.'
      case 'auth/weak-password': return 'Choose a stronger password.'
      case 'auth/too-many-requests': return 'Too many attempts. Please try again later.'
      case 'auth/network-request-failed': return 'Check your connection and try again.'
    }
  }
  return 'Unable to reach your account. Please try again.'
}

export function AuthPage({ mode }: { mode: keyof typeof titles }) {
  const { user, loading, login, register, resetPassword } = useAuth()
  const { state } = useLocation()
  const destination = workspaces.find(page => page.path === state?.from)?.path
  const [error, setError] = useState('')
  const [sent, setSent] = useState(false)
  const [busy, setBusy] = useState(false)
  const reset = mode === 'reset'
  if (loading) return <p role="status">Checking session…</p>
  if (user) return <Navigate replace to={destination ?? "/"}/>

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const data = new FormData(event.currentTarget)
    const email = String(data.get('email')).trim()
    const password = String(data.get('password'))
    setBusy(true)
    setError('')
    try {
      if (reset) {
        await resetPassword(email)
        setSent(true)
      } else if (mode === 'register') await register(email, password)
      else await login(email, password)
    } catch (e) {
      if (reset && e instanceof FirebaseError && e.code === 'auth/user-not-found') setSent(true)
      else setError(message(e))
    } finally {
      setBusy(false)
    }
  }

  return <section className="auth-card">
    <img src="/soundhub.svg" alt="" width="42"/>
    <h1>{titles[mode]}</h1>
    {auth?.emulatorConfig && <p className="mb-5">Local Firebase emulator · Use test credentials only.</p>}
    {sent ? <p role="status">If an account exists, check your inbox for a password reset link.</p> :
      <form onSubmit={submit} className="grid gap-5">
        <label>Email<input required type="email" name="email" autoComplete="email" placeholder="you@example.com"/></label>
        {!reset && <label>Password<input required type="password" name="password"
          autoComplete={mode === 'login' ? 'current-password' : 'new-password'}
          minLength={mode === 'register' ? 6 : 1} placeholder={mode === 'register' ? 'At least 6 characters' : 'Your password'}/></label>}
        {mode === 'login' && <Link to="/reset" state={state}>Forgot password?</Link>}
        {error && <p role="alert">{error}</p>}
        {!auth && <p role="alert">Firebase isn’t configured. Set the web API key or start in emulator mode.</p>}
        <button className="primary" disabled={busy || !auth}>{busy ? 'Please wait…' : reset ? 'Send reset link' : titles[mode]}</button>
      </form>}
    <p className="mt-6 text-center">{mode === 'login'
      ? <>New to SoundHub? <Link to="/register" state={state}>Create account</Link></>
      : <Link to="/login" state={state}>Back to sign in</Link>}</p>
  </section>
}
