// Launched by tests/e2e/cloud.py against a disposable local gateway and real Firebase.
import assert from 'node:assert/strict'
import { randomBytes, randomUUID } from 'node:crypto'
import { execFileSync } from 'node:child_process'
import { setTimeout as delay } from 'node:timers/promises'
import { applicationDefault, deleteApp, initializeApp } from 'firebase-admin/app'
import { getAuth } from 'firebase-admin/auth'
import { getFirestore } from 'firebase-admin/firestore'
import { getStorage } from 'firebase-admin/storage'
import { signIn } from './email.mjs'
import { firestoreFor } from './firestore.mjs'

const base = process.argv[2]
assert.match(base, /^http:\/\/127\.0\.0\.1:\d+$/)
const projectId = process.env.FIREBASE_PROJECT_ID
assert.equal(projectId, 'sound-hub-4436a')
assert.equal(process.env.FIREBASE_STORAGE_BUCKET, projectId + '.firebasestorage.app')
assert.ok(!Object.entries(process.env).some(([key, value]) => key.endsWith('_EMULATOR_HOST') && value))
const app = initializeApp({ projectId, credential: applicationDefault(), storageBucket: process.env.FIREBASE_STORAGE_BUCKET })
const auth = getAuth(app)
const db = getFirestore(app)
const bucket = getStorage(app).bucket()
const created = []
let trackId
let uploaded = false

async function account(role) {
  const password = randomBytes(32).toString('hex')
  const email = 'soundhub-' + randomUUID() + '@example.test'
  const user = await auth.createUser({ email, password })
  created.push(user.uid)
  await auth.setCustomUserClaims(user.uid, { role })
  const session = await signIn(email, password)
  const claims = await auth.verifyIdToken(session.idToken)
  assert.equal(claims.uid, user.uid)
  assert.equal(claims.role, role)
  return session
}

async function request(session, path, expected, method = 'GET', body) {
  const headers = { Authorization: 'Bearer ' + session.idToken }
  if (body && !(body instanceof FormData)) {
    headers['Content-Type'] = 'application/json'
    body = JSON.stringify(body)
  }
  const response = await fetch(base + '/api/v1/' + path, { method, headers, body, redirect: 'error' })
  assert.equal(response.status, expected, method + ' ' + path + ' returned ' + response.status)
  return response
}

async function eventually(name, check) {
  for (let n = 0; n < 45; n++) {
    if (await check()) return
    await delay(1500)
  }
  throw new Error('Timed out waiting for ' + name)
}

async function verify() {
  const buyer = await account('LISTENER')
  const artist = await account('ARTIST')
  const admin = await account('ADMIN')
  await request(buyer, 'tracks', 200)
  await request(buyer, 'tracks', 403, 'POST', {})
  await request(artist, 'tracks?scope=studio', 200)
  const track = await (await request(artist, 'tracks', 201, 'POST', {
    title: 'SoundHub cloud check', artist: 'Test', genre: 'Ambient', classification: 'PREMIUM',
  })).json()
  trackId = track.id
  const path = 'tracks/' + trackId
  await request(admin, path, 200)
  await request(buyer, path, 403)
  console.log('PASS Cloud email sign-in, three custom roles, gateway JWT and draft privacy')

  const [available] = await bucket.exists()
  let sound
  if (available) {
    sound = execFileSync('ffmpeg', ['-v','error','-f','lavfi','-i','sine=duration=3','-f','mp3','pipe:1'])
    const form = new FormData()
    form.append('file', new Blob([sound], { type: 'audio/mpeg' }), 'test.mp3')
    uploaded = true
    await request(artist, path + '/audio', 204, 'PUT', form)
  } else console.log('SKIP Audio upload and playback require the Storage bucket')
  await request(artist, path + '/publish', 200, 'POST')
  if (available) await request(buyer, path + '/audio', 403)
  const order = await (await request(buyer, 'orders', 201, 'POST', { trackId, offer: 'PERSONAL' })).json()
  await eventually('license issuance', async () => {
    const current = await (await request(buyer, 'orders/' + order.id, 200)).json()
    return current.status === 'COMPLETED' && current.licenseId
  })
  console.log('PASS Real Firebase buyer, local simulated payment and license issuance')
  if (available) {
    const audio = await request(buyer, path + '/audio', 200)
    assert.deepEqual(Buffer.from(await audio.arrayBuffer()), sound)
    console.log('PASS Protected upload and licensed playback')
  }

  const events = db.collection('purchaseEvents').where('ownerUid', '==', buyer.localId)
  await eventually('RabbitMQ bridge', async () => (await events.get()).docs.some(doc =>
    doc.get('correlationId') === order.id && doc.get('trackId') === trackId && doc.get('type') === 'LicenseIssued'))
  console.log('PASS RabbitMQ to real Firestore with buyer UID and correlation ID')
  if (process.env.CHECK_LIVE_FUNCTION !== 'true') {
    console.log('SKIP Notification delivery until notifyPurchase and rules are deployed')
    return
  }
  await eventually('inbox', async () => {
    const { notifications } = await firestoreFor(buyer).listNotifications()
    return ['PurchaseCompleted','LicenseIssued'].every(type =>
      notifications.some(n => n.type === type && n.correlationId === order.id))
  })
  console.log('PASS Cloud Function and owner inbox')
}

try {
  await verify()
} catch (error) {
  console.error('Cloud check failed', error.code ?? error.name, error.message?.split('\n')[0].slice(0,160))
  process.exitCode = 1
} finally {
  const cleanup = created.map(async uid => {
    await auth.deleteUser(uid)
    const events = await db.collection('purchaseEvents').where('ownerUid', '==', uid).get()
    await Promise.all(events.docs.map(doc => doc.ref.delete()))
    await db.recursiveDelete(db.collection('profiles').doc(uid))
  })
  if (uploaded) cleanup.push(bucket.deleteFiles({ prefix: 'tracks/' + trackId + '/' }))
  const results = await Promise.allSettled(cleanup)
  if (results.some(r => r.status === 'rejected')) {
    console.error('Check cleanup for temporary UIDs', created, results.map(r => r.reason?.code))
    process.exitCode = 1
  } else console.log('Cleaned up temporary cloud test accounts and data')
  await deleteApp(app)
}
