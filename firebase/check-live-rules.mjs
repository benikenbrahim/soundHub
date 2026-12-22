// Opt-in live check. Run node --env-file=.env --env-file=.env.cloud firebase/check-live-rules.mjs
import assert from 'node:assert/strict'
import { randomUUID, randomBytes } from 'node:crypto'
import { initializeApp, applicationDefault, deleteApp } from 'firebase-admin/app'
import { getAuth } from 'firebase-admin/auth'
import { getFirestore, FieldValue } from 'firebase-admin/firestore'
import { documents, projectId } from './firestore-config.mjs'
import { signIn } from './email.mjs'
import { firestoreFor } from './firestore.mjs'

assert.equal(projectId, 'sound-hub-4436a')
assert.equal(documents, 'https://firestore.googleapis.com/v1/projects/sound-hub-4436a/databases/(default)/documents')
const app = initializeApp({ projectId, credential: applicationDefault() })
const auth = getAuth(app)
const db = getFirestore(app)
const created = []
const event = db.collection('purchaseEvents').doc('rules-check-' + randomUUID())
let denied = 0

async function account(role) {
  const email = 'rules-check-' + randomUUID() + '@example.test'
  const password = randomBytes(32).toString('hex')
  const { uid } = await auth.createUser({ email, password })
  created.push(uid)
  await auth.setCustomUserClaims(uid, { role })
  const user = await signIn(email, password)
  const claims = await auth.verifyIdToken(user.idToken)
  assert.equal(claims.uid, uid)
  assert.equal(claims.role, role)
  return user
}

// Client requests use only Firebase ID tokens. Admin credentials would bypass rules.
async function reject(user, path, method = 'GET', fields) {
  const headers = { 'Content-Type': 'application/json' }
  if (user) headers.Authorization = 'Bearer ' + user.idToken
  const res = await fetch(documents + '/' + path, {
    method, headers, redirect: 'error', body: fields && JSON.stringify({ fields }),
  })
  assert.equal(res.status, 403, method + ' ' + path + ' returned ' + res.status)
  assert.equal((await res.json()).error.status, 'PERMISSION_DENIED')
  denied++
}

try {
  const owner = await account('LISTENER')
  const other = await account('ADMIN')
  const client = firestoreFor(owner)
  const profile = 'profiles/' + owner.localId
  const inbox = profile + '/notifications'
  const notice = db.collection(inbox).doc()
  const name = { displayName: { stringValue: 'Test' } }
  const role = { role: { stringValue: 'ADMIN' } }
  await reject(owner, profile, 'PATCH', { ...name, ...role })
  await client.saveProfile({ displayName: 'Owner' })
  await client.saveProfile({ bio: 'Music' })
  assert.deepEqual(await client.getProfile(), { displayName: 'Owner', bio: 'Music' })
  await reject(owner, profile + '?updateMask.fieldPaths=role', 'PATCH', role)
  await reject(owner, profile, 'DELETE')
  await reject(owner, 'profiles')
  console.log('PASS owner profile create, read and update, protected roles and private collection')

  await notice.create({ title: 'Test', message: 'Private', read: false, createdAt: FieldValue.serverTimestamp() })
  for (const read of [false, true, false]) {
    await client.setRead(notice.id, read)
    const { notifications } = await client.listNotifications()
    assert.equal(notifications.length, 1)
    assert.equal(notifications[0].read, read)
    assert.equal(notifications[0].message, 'Private')
  }
  await reject(owner, inbox + '/forged', 'PATCH', { title: { stringValue: 'Fake' } })
  await reject(owner, notice.path + '?updateMask.fieldPaths=message', 'PATCH', { message: { stringValue: 'Changed' } })
  await reject(owner, notice.path, 'DELETE')
  console.log('PASS owner inbox query and read/unread updates, immutable notification content')
  for (const caller of [null, other]) {
    await reject(caller, profile)
    await reject(caller, profile, 'PATCH', name)
    await reject(caller, inbox)
    await reject(caller, notice.path)
    await reject(caller, notice.path + '?updateMask.fieldPaths=read', 'PATCH', { read: { booleanValue: true } })
  }
  await reject(owner, 'profiles/' + other.localId, 'PATCH', name)
  for (const caller of [owner, other, null]) {
    await reject(caller, event.path)
    await reject(caller, event.path, 'PATCH', { ownerUid: { stringValue: owner.localId } })
  }
  console.log('PASS anonymous, cross-account, ADMIN and event restrictions', denied, 'expected denials')
} finally {
  const cleanup = await Promise.allSettled([
    ...created.map(uid => auth.deleteUser(uid)),
    ...created.map(uid => db.recursiveDelete(db.collection('profiles').doc(uid))),
    event.delete(),
  ])
  await deleteApp(app)
  assert.ok(cleanup.every(r => r.status === 'fulfilled'), 'Check temporary data for ' + created.join(', '))
  console.log('Cleaned up temporary accounts and documents')
}
