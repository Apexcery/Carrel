// The README's screenshots of the website (docs/images/web-*.webp), in both themes. The API answers with fixtures.ts,
// and the reader is signed in with a made-up session that's never refreshed, so nothing reaches the API or Supabase.

import { writeFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { test, type Page } from '@playwright/test'
import { loadEnv } from 'vite'
import { API_URL, TODAY, USERNAME, fixtures } from './fixtures.ts'

const env = loadEnv('development', fileURLToPath(new URL('..', import.meta.url)), 'VITE_')
const SUPABASE_URL = env.VITE_SUPABASE_URL
/** Where supabase-js keeps the session, as sb-<project ref>-auth-token. */
const SESSION_KEY = `sb-${new URL(SUPABASE_URL).hostname.split('.')[0]}-auth-token`
const IMAGES = new URL('./images/', import.meta.url)
const OUTPUT = new URL('../../docs/images/', import.meta.url)
const RESPONSES = fixtures()

const PAGES = [
  { name: 'home', path: '/' },
  { name: 'book', path: '/books/7' },
  { name: 'profile', path: `/@${USERNAME}` },
]

for (const theme of ['light', 'dark'] as const) {
  for (const { name, path } of PAGES) {
    test(`web-${name}-${theme}`, async ({ page }) => {
      await page.clock.setFixedTime(new Date(`${TODAY}T12:00:00`))
      await page.emulateMedia({ colorScheme: theme })
      await page.addInitScript(
        ({ key, session, theme }) => {
          localStorage.setItem(key, JSON.stringify(session))
          localStorage.setItem('carrel-theme', theme)
        },
        { key: SESSION_KEY, session: fakeSession(), theme },
      )
      await mockApi(page)
      await page.route(`${SUPABASE_URL}/**`, (route) => route.fulfill({ status: 404, json: {} }))

      await page.goto(path)
      await page.waitForLoadState('networkidle')
      await page.evaluate(() => document.fonts.ready)
      // Covers fade in.
      await page.waitForTimeout(500)
      writeFileSync(new URL(`web-${name}-${theme}.webp`, OUTPUT), await webp(page, await page.screenshot()))
    })
  }
}

/** Answers the API's requests with the fixtures, and /images/ with the pictures beside them. */
async function mockApi(page: Page) {
  const cors = { 'access-control-allow-origin': '*', 'access-control-allow-headers': '*', 'access-control-allow-methods': '*' }
  await page.route(`${API_URL}/**`, (route) => {
    const request = route.request()
    const { pathname } = new URL(request.url())
    if (request.method() === 'OPTIONS') return route.fulfill({ status: 204, headers: cors })
    if (pathname.startsWith('/images/')) {
      return route.fulfill({ path: fileURLToPath(new URL(pathname.slice('/images/'.length), IMAGES)), headers: cors })
    }
    const body = request.method() === 'GET' ? RESPONSES[pathname] : undefined
    return route.fulfill(body === undefined ? { status: 404, json: {}, headers: cors } : { json: body, headers: cors })
  })
}

/** A session for the fixtures' reader that doesn't expire for ten years, so supabase-js never refreshes it. */
function fakeSession() {
  const expiresIn = 10 * 365 * 24 * 60 * 60
  const expiresAt = Math.floor(new Date(`${TODAY}T12:00:00`).getTime() / 1000) + expiresIn
  const user = { id: '00000000-0000-4000-8000-000000000001', aud: 'authenticated', role: 'authenticated', email: 'eleanor@example.com' }
  const encode = (value: object) => Buffer.from(JSON.stringify(value)).toString('base64url')
  const accessToken = `${encode({ alg: 'HS256', typ: 'JWT' })}.${encode({ sub: user.id, role: user.role, exp: expiresAt })}.screenshots`
  return { access_token: accessToken, refresh_token: 'screenshots', token_type: 'bearer', expires_in: expiresIn, expires_at: expiresAt, user }
}

/** The screenshot as WebP, encoded by the browser (Playwright only takes PNG and JPEG). */
async function webp(page: Page, png: Buffer): Promise<Buffer> {
  const dataUrl = await page.evaluate(async (src) => {
    const image = new Image()
    image.src = src
    await image.decode()
    const canvas = document.createElement('canvas')
    canvas.width = image.width
    canvas.height = image.height
    canvas.getContext('2d')!.drawImage(image, 0, 0)
    return canvas.toDataURL('image/webp', 0.85)
  }, `data:image/png;base64,${png.toString('base64')}`)
  return Buffer.from(dataUrl.slice(dataUrl.indexOf(',') + 1), 'base64')
}
