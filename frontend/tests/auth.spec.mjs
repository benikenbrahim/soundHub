import { verifyProfile, verifyAccountSwitch } from './account.mjs'
import { verifyAdmin, verifyDenied } from './admin.mjs'
import { verifyStudio } from './studio.mjs'
// Run with the local Auth emulator and an emulator-configured Compose gateway.
import { verifyCatalog } from './catalog.mjs'
import assert from 'node:assert/strict'
import { randomUUID } from 'node:crypto'
import { execFileSync } from 'node:child_process'
import { test } from '@playwright/test'
import { createServer } from 'vite'

const host = process.env.FIREBASE_AUTH_EMULATOR_HOST || '127.0.0.1:9099'
assert.match(host, /^127\.0\.0\.1:\d+$/)
assert.match(process.env.GATEWAY_TARGET ?? '', /^http:\/\/127\.0\.0\.1:\d+$/)
Object.assign(process.env, {
  VITE_FIREBASE_PROJECT_ID: 'demo-soundhub', VITE_FIREBASE_API_KEY: 'demo-key',
  VITE_FIREBASE_AUTH_EMULATOR_HOST: host, VITE_API_ORIGIN: '',
})
let server, url
test.beforeAll(async () => {
  server = await createServer({ mode: 'emulator', server: { host: '127.0.0.1', port: 0 } })
  await server.listen()
  url = server.resolvedUrls.local[0]
})
test.afterAll(async () => { await server?.close() })
test.beforeEach(async ({ page }) => { page.setDefaultTimeout(15000) })
test.afterEach(async ({ page }) => {
  assert.deepEqual((await page.pageErrors()).map(error => error.message), [])
})

async function register(page) {
  const button = name => page.getByRole('button', { name, exact: true })
  const link = name => page.getByRole('link', { name, exact: true })
  const heading = name => page.getByRole('heading', { name, exact: true }).waitFor()
  const email = randomUUID() + '@example.test'
  const password = randomUUID()
  async function credentials(pass = password) {
    await page.getByLabel('Email', { exact: true }).fill(email)
    await page.getByLabel('Password', { exact: true }).fill(pass)
  }
  await page.goto(url + 'orders')
  await heading('Sign in')
  await link('Create account').click()
  await heading('Create account')
  await credentials()
  const registration = page.waitForResponse(r => r.url().includes('accounts:signUp') && r.request().method() === "POST")
  await button('Create account').click()
  const { localId } = await (await registration).json()
  await heading('My purchases')
  return { button, link, heading, localId, credentials, email, password }
}

async function changeRole(page, session, role) {
  const { button, link, heading, localId } = session
  execFileSync(process.execPath, ['../firebase/roles.mjs', localId, role], {
    env: { ...process.env, FIREBASE_PROJECT_ID: 'demo-soundhub', FIREBASE_AUTH_EMULATOR_HOST: host },
  })
  await button('Profile').click()
  await button('Refresh access').click()
  await page.getByRole('dialog').getByText(role, { exact: true }).waitFor()
  await button('Close').click()
  assert.equal(await link('Administration').count(), Number(role === 'ADMIN'))
  assert.equal(await link('My purchases').count(), Number(role !== 'ARTIST'))
  assert.equal(await link('Artist studio').count(), Number(role === 'ARTIST'))
  const title = { ARTIST: 'Artist studio', ADMIN: 'Administration', LISTENER: 'My purchases' }[role]
  await link(title).click()
  await heading(title)
}

test('Authentication, password reset, logout, media cleanup and protected routes', async ({ page }) => {
  const { button, link, heading, email, credentials, password: oldPassword } = await register(page)
  assert.equal(await link('Artist studio').count(), 0)
  await page.reload()
  await heading('My purchases')
  await page.goto(url + 'admin')
  await heading('Access denied')
  await link('Back to Discover').click()
  if (process.env.TEST_PAID_TRACK) {
    await button('Play now').click()
    await page.waitForFunction(() => !document.querySelector('audio').paused)
  } else await page.getByText('No published tracks yet').waitFor()
  await button('Profile').click()
  await button('Sign out').click()
  await page.locator('header').getByRole('link', { name: 'Sign in', exact: true }).click()
  await link('Forgot password?').click()
  await heading('Reset password')
  await page.getByLabel('Email').fill(email)
  await button('Send reset link').click()
  await page.getByText(/check your inbox/).waitFor()
  const codes = await (await fetch('http://' + host + '/emulator/v1/projects/demo-soundhub/oobCodes')).json()
  const reset = codes.oobCodes.find(code => code.email === email && code.requestType === 'PASSWORD_RESET')
  assert.ok(reset)
  const password = randomUUID()
  const changed = await fetch('http://' + host + '/identitytoolkit.googleapis.com/v1/accounts:resetPassword?key=demo-key', {
    method: 'POST', headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ oobCode: reset.oobCode, newPassword: password }),
  })
  assert.equal(changed.status, 200)
  await link('Back to sign in').click()
  await heading('Sign in')
  await credentials(oldPassword)
  await button('Sign in').click()
  await page.getByRole('alert').waitFor()
  await credentials(password)
  await button('Sign in').click()
  await link('My purchases').waitFor()
  assert.equal(await page.locator('audio').evaluate(a => a.src), '')
  console.log('PASS Registration, persistence, protected routes, logout, reset link, invalid and valid sign-in, logout media cleanup')

})

test('Token refresh, role navigation, authenticated search and mobile menu', async ({ page }) => {
  const session = await register(page)
  const { button, link, heading } = session
  async function search(term) {
    const result = page.waitForResponse(r => r.url().includes('/api/v1/tracks?'))
    await page.getByLabel('Search music').fill(term)
    const response = await result
    assert.equal(response.status(), 200)
    assert.ok((await response.request().headerValue('authorization'))?.startsWith('Bearer '))
  }
  await search('first')
  for (const role of ['ARTIST', 'ADMIN', 'LISTENER']) {
    await changeRole(page, session, role)
    await search(role)
  }
  await page.setViewportSize({ width: 360, height: 800 })
  await button('Open navigation').click()
  await link('My purchases').click()
  await heading('My purchases')
})

if (process.env.TEST_PAID_TRACK) {
  const track = process.env.TEST_PAID_TRACK
  test('Listener playback, purchases, licensing, refund and access revocation', async ({ page }) => {
    const { link, localId } = await register(page)
    if (process.env.TEST_ACCOUNT) await verifyProfile(page, localId)
    await link('Discover').click()
    await verifyCatalog(page, track)
    if (process.env.TEST_ACCOUNT) await verifyAccountSwitch(page)
  })

  test('Artist cannot moderate a different owner’s release', async ({ page }) => {
    await changeRole(page, await register(page), 'ARTIST')
    await verifyDenied(page, track)
  })

  test('Administrator catalog accuracy, moderation and recovery', async ({ page }) => {
    await changeRole(page, await register(page), 'ADMIN')
    await verifyAdmin(page, track)
  })

  if (process.env.TEST_STUDIO) {
    test('Artist creates, uploads, edits, publishes and archives a release', async ({ page }) => {
      await changeRole(page, await register(page), 'ARTIST')
      await verifyStudio(page)
    })
  }
}
