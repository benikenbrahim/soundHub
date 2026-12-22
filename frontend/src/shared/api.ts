import { auth } from './firebase'

const origin = import.meta.env.VITE_API_ORIGIN || ''

export class ApiError extends Error {
  constructor(public readonly status: number, message: string) {
    super(message)
  }
}

async function bearer() {
  await auth?.authStateReady()
  const user = auth?.currentUser
  if (!user) throw new ApiError(401, 'Sign in to access the catalog.')
  return 'Bearer ' + await user.getIdToken()
}

// Paths are application-owned. Only send credentials to the configured gateway.
export async function api(path: `/api/v1/${string}` | '/actuator/health', options: RequestInit = {}) {
  const headers = new Headers(options.headers)
  if (path !== '/actuator/health') {
    headers.set('Authorization', await bearer())
  }
  const response = await fetch(new URL(path, origin || window.location.origin), {
    ...options, headers, redirect: 'error',
  })
  if (!response.ok) {
    const problem = await response.json().catch(() => null)
    throw new ApiError(response.status, problem?.detail ?? 'Gateway request failed.')
  }
  return response
}

// Fetch has no upload progress events. Use the same gateway and token for multipart uploads.
export async function uploadMedia(id: string, kind: 'audio' | 'cover', file: File,
                                  signal: AbortSignal, progress: (percent: number) => void) {
  const token = await bearer()
  signal.throwIfAborted()
  const body = new FormData()
  body.append('file', file)
  return new Promise<void>((resolve, reject) => {
    const xhr = new XMLHttpRequest()
    xhr.open('PUT', new URL('/api/v1/tracks/' + id + '/' + kind, origin || window.location.origin))
    xhr.setRequestHeader('Authorization', token)
    xhr.timeout = 120000
    const abort = () => xhr.abort()
    signal.addEventListener('abort', abort)
    xhr.onloadend = () => signal.removeEventListener('abort', abort)
    xhr.upload.onprogress = e => {
      if (e.lengthComputable) progress(Math.floor(100 * e.loaded / e.total))
    }
    xhr.onload = () => {
      if (xhr.status === 204) return resolve()
      const messages: Record<number, string> = {
        401: 'Sign in again.', 403: 'You cannot edit this track.', 409: 'Only drafts accept uploads.',
        413: 'This file is too large.', 415: 'Invalid or unsupported file.',
      }
      reject(new ApiError(xhr.status, messages[xhr.status] ?? 'Storage unavailable. Retry the upload.'))
    }
    xhr.onerror = xhr.ontimeout = () => reject(new Error('Upload interrupted. Check your connection.'))
    xhr.onabort = () => reject(new Error('Upload cancelled.'))
    xhr.send(body)
  })
}
