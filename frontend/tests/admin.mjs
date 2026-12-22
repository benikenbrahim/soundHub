import assert from 'node:assert/strict'

export async function verifyDenied(page, id) {
  const status = await page.evaluate(async id => {
    const { api } = await import('/src/shared/api.ts')
    try {
      return (await api('/api/v1/tracks/' + id + '/unpublish', {
        method: 'POST', headers: { 'X-SoundHub-Role': 'ADMIN' },
      })).status
    } catch (e) { return e.status }
  }, id)
  assert.equal(status, 403)
}

export async function verifyAdmin(page, id) {
  const admin = page.locator('.admin')
  const click = name => admin.getByRole('button', { name, exact: true }).click()
  async function counts(expected) {
    await admin.locator("dd").first().filter({ hasText: String(expected[0]) }).waitFor()
    assert.deepEqual(await admin.locator('dd').allTextContents(), expected.map(String))
  }
  await counts([3, 1, 2, 1])
  await admin.getByText(/Business reports unavailable/).waitFor()
  await admin.locator('.recharts-bar-rectangle').first().waitFor()
  await admin.locator('.recharts-pie-sector').first().waitFor()
  await page.getByLabel('Creation date').selectOption('7')
  await counts([3, 1, 2, 1])
  const size = page.viewportSize()
  await page.setViewportSize({ width: 360, height: 800 })
  assert.ok(await admin.evaluate(el => el.scrollWidth <= el.clientWidth))
  await page.setViewportSize(size)
  await click('Review Horizon')
  await click('Unpublish')
  await click('Confirm unpublish')
  await counts([2, 1, 1, 1])
  await click('Close review')
  await admin.getByLabel('Find a track').fill(id)
  await click('Review by ID')
  await click('Archive')
  await click('Cancel')
  await click('Publish')
  await click('Confirm publish')
  await counts([3, 1, 2, 1])
  await click('Close review')
  // Block only catalog traffic in Chrome. A global offline event pauses TanStack retries.
  const network = await page.context().newCDPSession(page)
  await network.send('Network.enable')
  await network.send('Network.setBlockedURLs', { urls: ['*/api/v1/tracks?*'] })
  try {
    const blocked = page.waitForEvent('requestfailed', request => request.url().includes('/api/v1/tracks?'))
    await click('Refresh')
    await blocked
    await admin.getByText(/Refresh failed/).waitFor()
    await counts([3, 1, 2, 1])
  } finally {
    await network.send('Network.setBlockedURLs', { urls: [] })
    await network.detach()
  }
  const restored = page.waitForResponse(r => r.url().includes('/api/v1/tracks?') && r.ok())
  await click('Refresh')
  await restored
  await admin.getByText(/Refresh failed/).waitFor({ state: 'hidden' })
  console.log('PASS Admin KPIs, Recharts, responsive layout, moderation, ID lookup, status refresh and stale data recovery')
}
