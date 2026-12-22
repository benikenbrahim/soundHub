import { initializeApp } from 'firebase/app'
import { browserLocalPersistence, connectAuthEmulator, initializeAuth } from 'firebase/auth'

const env = import.meta.env
const projectId = env.VITE_FIREBASE_PROJECT_ID
export const emulated = env.MODE === 'emulator'
const emulator = env.VITE_FIREBASE_AUTH_EMULATOR_HOST

function configure() {
  if (!projectId || !env.VITE_FIREBASE_API_KEY) return null
  if (emulated !== projectId.startsWith('demo-') || emulated !== Boolean(emulator)
      || emulated !== Boolean(env.VITE_FIREBASE_STORAGE_BUCKET?.startsWith('demo-'))
      || (!emulated && (env.VITE_FIRESTORE_EMULATOR_HOST || env.VITE_FIREBASE_STORAGE_EMULATOR_HOST))) {
    throw new Error('Firebase configuration does not match the selected cloud or emulator mode.')
  }
  const app = initializeApp({
    projectId,
    apiKey: env.VITE_FIREBASE_API_KEY,
    messagingSenderId: env.VITE_FIREBASE_MESSAGING_SENDER_ID,
    appId: env.VITE_FIREBASE_APP_ID,
    authDomain: env.VITE_FIREBASE_AUTH_DOMAIN,
    storageBucket: env.VITE_FIREBASE_STORAGE_BUCKET,
  })
  const auth = initializeAuth(app, { persistence: browserLocalPersistence })
  if (emulated && !auth.emulatorConfig) connectAuthEmulator(auth, 'http://' + emulator, { disableWarnings: true })
  return auth
}

export const auth = configure()
