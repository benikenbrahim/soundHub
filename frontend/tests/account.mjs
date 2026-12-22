import assert from 'node:assert/strict'
import { randomUUID } from 'node:crypto'

const button = (page, name) => page.getByRole('button', { name, exact: true })
const other = { email: randomUUID() + '@example.test', password: randomUUID() }
const png = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=', 'base64')

export async function verifyProfile(page, uid) {
  await button(page, 'Profile').click()
  await button(page, 'Edit profile').click()
  await page.getByLabel('Display name').fill('Moon River')
  await page.getByRole('textbox', { name: 'Bio', exact: true }).fill('Synths and strings')
  await page.getByLabel('Show unread first').check()
  await page.locator('input[type=file]').setInputFiles({ name: 'photo.png', mimeType: 'image/png', buffer: png })
  await page.getByText('photo.png').waitFor()
  await button(page, 'Save profile').click()
  await page.getByText('Profile saved.').waitFor({ timeout: 30000 })
  await button(page, 'Close').click()
  await page.reload()
  await page.locator('header').getByText('Moon River').waitFor()
  await page.waitForFunction(() => document.querySelector('header img.avatar')?.naturalWidth === 1)
  await button(page, 'Profile').click()
  await button(page, 'Edit profile').click()
  assert.equal(await page.getByRole('textbox', { name: 'Bio', exact: true }).inputValue(), 'Synths and strings')
  assert.ok(await page.getByLabel('Show unread first').isChecked())
  await button(page, 'Close').click()
  await button(page, 'Notifications').click()
  await page.getByText('No notifications yet.').waitFor()
  await button(page, 'Close').click()

  const auth = process.env.FIREBASE_AUTH_EMULATOR_HOST
  const signup = await fetch('http://' + auth + '/identitytoolkit.googleapis.com/v1/accounts:signUp?key=demo-key', {
    method: 'POST', headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ ...other, returnSecureToken: true }),
  })
  assert.equal(signup.status, 200)
  const { idToken } = await signup.json()
  const path = encodeURIComponent('avatars/' + uid + '/picture')
  const bucket = 'http://' + process.env.FIREBASE_STORAGE_EMULATOR_HOST + '/v0/b/demo-soundhub.firebasestorage.app/o'
  const headers = { Authorization: 'Firebase ' + idToken }
  assert.equal((await fetch(bucket + '/' + path + '?alt=media', { headers })).status, 403)
  const overwrite = await fetch(bucket + '?name=' + path, {
    method: 'POST', body: png, headers: { ...headers, 'Content-Type': 'image/png', 'X-Goog-Upload-Protocol': 'raw' },
  })
  assert.equal(overwrite.status, 403)
  console.log('PASS Private avatar, saved profile, preferences, empty inbox and cross-user Storage denial')
}

export async function verifyInbox(page, refunded) {
  const badge = page.locator('header .badge')
  await badge.filter({ hasText: /^2$/ }).waitFor({ timeout: 60000 })
  await button(page, 'Notifications').click()
  const inbox = page.getByRole('dialog')
  const purchase = inbox.locator('article').filter({ hasText: 'Purchase completed' })
  await purchase.waitFor()
  await inbox.getByText('License issued', { exact: true }).waitFor()
  if (refunded) {
    await inbox.getByText('Payment refunded', { exact: true }).waitFor()
    assert.equal(await inbox.locator('article').count(), 3)
    await button(purchase, 'Mark unread').waitFor()
  } else {
    await button(purchase, 'Mark read').click()
    await badge.filter({ hasText: /^1$/ }).waitFor()
    await button(inbox, 'Unread (1)').click()
    await purchase.waitFor({ state: 'hidden' })
    await button(inbox, 'All').click()
    await button(purchase, 'Mark unread').click()
    await badge.filter({ hasText: /^2$/ }).waitFor()
    await button(purchase, 'Mark read').click()
    await badge.filter({ hasText: /^1$/ }).waitFor()
  }
  await button(page, 'Close').click()
  console.log('PASS Live notification delivery and read state', refunded ? 'refund' : 'purchase and license')
}

export async function verifyAccountSwitch(page) {
  await page.setViewportSize({ width: 1280, height: 850 })
  await button(page, 'Profile').click()
  await button(page, 'Sign out').click()
  await page.locator('header').getByRole('link', { name: 'Sign in' }).click()
  assert.equal(await page.locator('header .badge, header img.avatar').count(), 0)
  await page.getByRole('heading', { name: 'Sign in', exact: true }).waitFor()
  await page.getByLabel('Email', { exact: true }).fill(other.email)
  await page.getByLabel('Password', { exact: true }).fill(other.password)
  const login = page.waitForResponse(r => r.url().includes('accounts:signInWithPassword') && r.request().method() === 'POST')
  await button(page, 'Sign in').click()
  assert.equal((await login).status(), 200)
  await button(page, 'Profile').waitFor()
  await button(page, 'Notifications').click()
  await page.getByText('No notifications yet.').waitFor()
  assert.equal(await page.locator('header .badge, header img.avatar').count(), 0)
  assert.equal(await page.getByText('Moon River', { exact: true }).count(), 0)
  console.log('PASS Logout and second account clear previous profile and inbox')
}
