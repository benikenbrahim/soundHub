import { collection, connectFirestoreEmulator, doc, getFirestore, onSnapshot, orderBy, query,
  setDoc, updateDoc, type Timestamp } from 'firebase/firestore'
import { connectStorageEmulator, getBlob, getStorage, ref, uploadBytes } from 'firebase/storage'
import { auth, emulated } from '../../shared/firebase'

export interface Profile {
  displayName?: string
  bio?: string
  showBadge?: boolean
  unreadFirst?: boolean
  avatarVersion?: string
}

export interface Notice {
  id: string
  title: string
  message: string
  createdAt: Timestamp
  read: boolean
  orderId?: string
}

const env = import.meta.env
const db = auth && getFirestore(auth.app)
const storage = auth && env.VITE_FIREBASE_STORAGE_BUCKET ? getStorage(auth.app) : null
if (db && emulated) {
  const [host, port] = (env.VITE_FIRESTORE_EMULATOR_HOST || '127.0.0.1:8180').split(':')
  connectFirestoreEmulator(db, host, Number(port))
  const [bucketHost, bucketPort] = (env.VITE_FIREBASE_STORAGE_EMULATOR_HOST || '127.0.0.1:9199').split(':')
  if (storage) connectStorageEmulator(storage, bucketHost, Number(bucketPort))
}

function profile(uid: string) {
  if (!db || auth?.currentUser?.uid !== uid) throw new Error('Session changed')
  return doc(db, 'profiles', uid)
}

export function subscribe(uid: string, onProfile: (value: Profile | null) => void,
                          onInbox: (value: Notice[] | null) => void) {
  const owner = profile(uid)
  const stopProfile = onSnapshot(owner, snap => onProfile(snap.data() ?? {}), () => onProfile(null))
  const inbox = query(collection(owner, 'notifications'), orderBy('createdAt', 'desc'))
  const stopInbox = onSnapshot(inbox, snap => {
    onInbox(snap.docs.map(item => ({ ...item.data(), id: item.id } as Notice)))
  }, () => onInbox(null))
  return () => { stopProfile(); stopInbox() }
}

export function setRead(uid: string, id: string, read: boolean) {
  return updateDoc(doc(profile(uid), 'notifications', id), { read })
}

function picture(uid: string) {
  if (!storage || auth?.currentUser?.uid !== uid) throw new Error('Storage unavailable')
  return ref(storage, 'avatars/' + uid + '/picture')
}

export async function loadPicture(uid: string) {
  return getBlob(picture(uid), 2 * 1024 * 1024)
}

export async function saveProfile(uid: string, fields: Profile, file?: File) {
  const owner = profile(uid)
  if (file) {
    await uploadBytes(picture(uid), file, { contentType: file.type, cacheControl: 'private,no-store' })
    fields.avatarVersion = crypto.randomUUID()
  }
  await setDoc(owner, fields, { merge: true })
}
