import { AuthProvider } from './features/auth/AuthContext'
import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { BrowserRouter } from 'react-router-dom'
import '@fontsource-variable/inter'
import './styles.css'
import './features/studio/studio.css'
import { App } from './app/App'

const queries = new QueryClient({ defaultOptions: { queries: { retry: false, staleTime: 30_000 } } })

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <QueryClientProvider client={queries}>
      <AuthProvider><BrowserRouter><App/></BrowserRouter></AuthProvider>
    </QueryClientProvider>
  </StrictMode>,
)
