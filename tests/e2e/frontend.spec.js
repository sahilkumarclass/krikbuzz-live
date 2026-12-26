import { test, expect } from '@playwright/test'

test('CricketData fixtures and scores match the backend and the old demo URL redirects', async ({ page }) => {
  const errors = []
  const upstream = []
  page.on('pageerror', e => errors.push(e.message))
  page.on('request', r => {
    const url = new URL(r.url())
    if (url.hostname === 'api.cricapi.com' || url.searchParams.has('apikey')) upstream.push(url.hostname)
  })
  const response = await page.request.get('/api/matches')
  expect(response.ok()).toBe(true)
  const matches = await response.json()
  expect(matches.length).toBeGreaterThan(0)
  expect(matches.every(m => m.source === 'CricketData' && m.simulated === false && m.id !== 'demo')).toBe(true)
  await page.goto('/match/demo')
  await expect(page).toHaveURL(new RegExp('/match/' + matches[0].id + '$'))
  await expect(page.locator('.scoreboard')).toContainText(matches[0].teamA.name)
  await expect(page.locator('.scoreboard')).toContainText(matches[0].teamB.name)
  await expect(page.locator('.fixture').first()).toContainText(matches[0].teamA.score || '—')
  await expect(page.locator('body')).not.toContainText(/simulation|predict the over|bowl one delivery/i)
  const sections = { LIVE: 'Live matches', SCHEDULED: 'Upcoming', COMPLETED: 'Results' }
  for (const [status, label] of Object.entries(sections)) {
    const game = matches.find(m => m.status === status)
    if (!game) continue
    await page.getByRole('link', { name: label, exact: true }).click()
    await expect(page.locator('.fixture').first()).toContainText(game.teamA.name)
    await page.getByRole('searchbox').fill('no matching fixture xyz')
    await expect(page.locator('.fixture')).toHaveCount(0)
    await page.getByRole('button', { name: 'Clear search' }).click()
    await expect(page.locator('.fixture').first()).toBeVisible()
  }
  await page.getByRole('link', { name: 'Scorecard' }).click()
  await expect(page.locator('table.results tbody tr')).toHaveCount(2)
  await page.getByRole('link', { name: 'Live chat' }).click()
  await expect(page.getByRole('button', { name: 'Sign in to chat' })).toBeVisible()
  await page.getByRole('button', { name: 'Sign in to chat' }).click()
  await expect(page.getByRole('dialog')).toBeVisible()
  expect(upstream).toEqual([])
  expect(errors).toEqual([])
})

test('mobile matches can be selected and reopened', async ({ page }) => {
  for (const width of [320, 390, 768]) {
    await page.setViewportSize({ width, height: 844 })
    await page.goto('/')
    await expect(page.locator('.fixture').first()).toBeVisible()
    const selected = page.locator('.fixture').last()
    const path = await selected.getAttribute('href')
    await selected.click()
    await page.reload()
    await expect(page.locator('.scoreboard')).toBeVisible()
    expect(new URL(page.url()).pathname).toBe(path)
    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(width)
  }
})
