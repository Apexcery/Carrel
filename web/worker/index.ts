/**
 * Link previews: when a chat app or social site fetches a shared link, puts the book's, series', author's, or reader's
 * details in the page's preview tags. Those apps don't run JavaScript, so they only see the page as it's sent.
 *
 * Modern browsers opening a page don't run this. Cloudflare serves files itself, and sends index.html to anything
 * opening a page (Sec-Fetch-Mode: navigate), so only requests that are neither arrive here. Leave run_worker_first out
 * of wrangler.jsonc: with it, readers would wait for the API, and get an error once the free plan's daily requests ran
 * out.
 */

interface Env {
  ASSETS: Fetcher
  API_URL: string
}

/** The API's LinkPreview. */
interface LinkPreview {
  title: string
  description: string | null
  imageUrl: string | null
}

/** How long to wait for the API, which can be slow to wake, before sending the general preview. */
const TIMEOUT_MS = 5000
/** Kept short, so a takedown or a profile going private soon reaches new previews. */
const CACHE_SECONDS = 600

/** Pages whose API preview has the same path. */
const BOOK_PAGE = /^\/(books\/(?:\d+|hardcover\/\d+|openlibrary\/OL\d+W)|(?:series|authors)\/hardcover\/\d+)\/?$/
/** A reader's profile, but not the pages under it. */
const PROFILE_PAGE = /^\/(?:@|%40)([A-Za-z0-9_-]{3,20})\/?$/

export default {
  async fetch(request, env, ctx) {
    const url = new URL(request.url)
    const path = previewPath(url.pathname)
    if (!path || request.method !== 'GET') {
      return env.ASSETS.fetch(request)
    }

    // The page is fetched afresh rather than with the request, whose If-None-Match could get an empty "not modified".
    const [page, preview] = await Promise.all([
      env.ASSETS.fetch(new URL('/', url)),
      // Any failure means the general preview: a link must always open.
      loadPreview(path, url, env, ctx).catch(() => null),
    ])
    return preview ? withPreview(page, preview) : page
  },
} satisfies ExportedHandler<Env>

/** The API's preview for a page, or null for pages that only have the general one. */
function previewPath(pathname: string): string | null {
  const page = BOOK_PAGE.exec(pathname)
  if (page) {
    return `/previews/${page[1]}`
  }
  const profile = PROFILE_PAGE.exec(pathname)
  return profile && `/previews/readers/${profile[1]}`
}

async function loadPreview(path: string, url: URL, env: Env, ctx: ExecutionContext): Promise<LinkPreview | null> {
  const key = new URL(path.toLowerCase(), url).href
  const cached = await caches.default.match(key)
  if (cached) {
    return cached.json()
  }
  const response = await fetch(`${env.API_URL}${path}`, { signal: AbortSignal.timeout(TIMEOUT_MS) })
  if (!response.ok) {
    return null
  }
  const preview = await response.json<LinkPreview>()
  const copy = Response.json(preview, { headers: { 'Cache-Control': `max-age=${CACHE_SECONDS}` } })
  ctx.waitUntil(caches.default.put(key, copy))
  return preview
}

/** The page with its general preview tags replaced. Without a description or picture, the general one stays. */
function withPreview(page: Response, { title, description, imageUrl }: LinkPreview): Response {
  const rewriter = new HTMLRewriter().on('meta[property="og:title"]', setContent(title))
  if (description) {
    rewriter.on('meta[property="og:description"]', setContent(description))
  }
  if (imageUrl) {
    rewriter
      .on('meta[property="og:image"]', setContent(imageUrl))
      // A cover or photo is shown small beside the text, not as a wide banner.
      .on('meta[name="twitter:card"]', setContent('summary'))
      // These describe Carrel's own picture.
      .on('meta[property^="og:image:"]', { element: (tag) => void tag.remove() })
  }
  const headers = new Headers(page.headers)
  // It identifies the page as it was before the change.
  headers.delete('ETag')
  return rewriter.transform(new Response(page.body, { status: page.status, headers }))
}

/** Sets a tag's text, which comes from outside sources. HTMLRewriter escapes quotes, but leaves & as it is. */
function setContent(text: string): HTMLRewriterElementContentHandlers {
  return { element: (tag) => void tag.setAttribute('content', text.replaceAll('&', '&amp;')) }
}
