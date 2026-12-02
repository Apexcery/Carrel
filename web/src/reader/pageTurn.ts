// The page-turning animation. The browser pictures the page before and after Readium turns it (a view transition), and
// the page curls over between the two (see pageCurl.ts), from level with where it was clicked: going forward, the page
// leaving curls over, showing the next one under it; going back, the page before curls back over the one showing. The
// turning page's picture is cut away where it lifts, and its back is drawn over it, solid, frame by frame: with two
// pages side by side, the left page of the spread after it, as in a book (see pageBack.ts); with one, paper, since the
// page after it is the one showing under it. Its shading and shadows are drawn on a canvas.
import type { EpubNavigator } from '@readium/navigator'
import { ReadingProgression } from '@readium/shared'
import { blankAt, hideBack, placeBack, prepareBack, showBack } from './pageBack'
import { backPlacement, clipPath, curlAt, drawCurl, mirror, type CurlLayout } from './pageCurl'

/** Whether the page turns with an animation, or straight away. */
export type PageTurn = 'animated' | 'instant'

export const PAGE_TURN_LABELS: Record<PageTurn, string> = { animated: 'Animated', instant: 'Instant' }

const KEY = 'carrel-reader-page-turn'

export function storedPageTurn(): PageTurn {
  try {
    return localStorage.getItem(KEY) === 'instant' ? 'instant' : 'animated'
  } catch {
    return 'animated'
  }
}

export function storePageTurn(turn: PageTurn) {
  try {
    localStorage.setItem(KEY, turn)
  } catch {
    // Kept for this visit only.
  }
}

/** A turn: Readium's, calling back whether the page moved. */
export type Turn = (done: (moved: boolean) => void) => void

/** Each page turn's transition, numbered, so only the latest tidies up after itself. */
let latest = 0
/** Whether a page is being turned (before the animation starts), when another turn waits for it rather than cutting it short. */
let turning = false
/** The turn asked for while one was being made (only the last), made as soon as that one has been. */
let waiting: (() => void) | null = null
/** The canvas the curl's shading and shadows are drawn on. */
let canvas: HTMLCanvasElement | null = null
/** The paper grain's stand-in, pictured over the turning page. */
let grain: HTMLDivElement | null = null
/** Whether a page is turning (from when it's pictured until it's curled over), and what's waiting for it to finish. */
let animating = false
let afterwards: (() => void)[] = []

/**
 * Runs `work` once the page has finished turning, or now if it isn't: what the reader does when the page arrives (the
 * bars, saving the place) would otherwise hold up the animation.
 */
export function whenTurned(work: () => void) {
  if (animating) afterwards.push(work)
  else work()
}

function finishedTurning() {
  animating = false
  const work = afterwards
  afterwards = []
  for (const run of work) run()
}

/** How long the page takes to curl over. */
const DURATION_MS = 650
/** The longest the page is held still waiting for Readium to turn it (it may be loading the next chapter). */
const HOLD_MS = 3000

// Only the page and its curl are pictured as a page turns (see styles.css), not the whole page, which carries on as it
// is underneath (and can still be clicked).
document.documentElement.style.viewTransitionName = 'none'

/**
 * Turns the page, `forward` or back, with the animation when it's on and can be shown: the browser has view
 * transitions, the reader hasn't asked their system for less motion, and the page is a reflowed chapter's frame
 * (`frameOf`), not a fixed layout's. Otherwise, and on the book's first or last page, the page turns (or doesn't) as before.
 * The page is lifted level with `grabY` (in the window), where it was clicked, or at its bottom corner (null).
 *
 * Nothing on the reader's page as a whole is restyled while a page turns, so the browser has as little as it can to do
 * each frame: the parts pictured are named on themselves, and the pictures are moved by animations of their own.
 */
export function animateTurn(
  navigator: EpubNavigator,
  frameOf: () => Window | null,
  forward: boolean,
  setting: PageTurn,
  grabY: number | null,
  turn: Turn,
) {
  // A turn asked for while one is still being made (Readium moving the page, perhaps loading the next chapter) waits
  // for it, so quick turns aren't lost; its frame is found then, as it may be the next chapter's.
  if (turning) {
    waiting = () => animateTurn(navigator, frameOf, forward, setting, grabY, turn)
    return
  }
  const frame = frameOf()
  const iframe = frame?.frameElement
  const holder = iframe?.parentElement
  const area = holder?.parentElement
  const context = canvasContext()
  if (
    setting === 'instant' ||
    !document.startViewTransition ||
    window.matchMedia('(prefers-reduced-motion: reduce)').matches ||
    !frame ||
    !iframe ||
    !holder ||
    !area ||
    !context
  ) {
    turn(() => {})
    return
  }
  const page = iframe.getBoundingClientRect()
  const box = holder.getBoundingClientRect()
  const book = area.getBoundingClientRect()
  if (page.width <= 0 || page.height <= 0 || book.width <= 0) {
    turn(() => {})
    return
  }

  // The page turns at its outer edge, about the spine: the left of one page, or the middle of two side by side. A book
  // read right to left is worked out as if read left to right, and mirrored.
  const ltr = navigator.readingProgression !== ReadingProgression.rtl
  const spread = frame.getComputedStyle(frame.document.documentElement).columnCount === '2'
  const pageLeft = ltr ? page.left - box.left : box.right - page.right
  const layout: CurlLayout = {
    width: box.width,
    height: box.height,
    left: spread ? pageLeft + page.width / 2 : pageLeft,
    right: pageLeft + page.width,
    top: page.top - box.top,
    bottom: page.bottom - box.top,
    grab: (grabY ?? page.bottom) - box.top,
  }
  const pageBox = { left: page.left - box.left, top: page.top - box.top, width: page.width }
  const colours = getComputedStyle(document.documentElement)
  const paper = colours.getPropertyValue('--paper').trim() || '#fff'
  const ink = colours.getPropertyValue('--ink').trim() || '#000'
  // The canvas covers the book's area, between the bars and the arrows, and the page curls no further. It's only made
  // anew when its size changes: that clears it and takes its memory again.
  const scale = window.devicePixelRatio || 1
  const surface = context.canvas
  Object.assign(surface.style, { left: `${book.left}px`, top: `${book.top}px`, width: `${book.width}px`, height: `${book.height}px` })
  const pixels = { width: Math.round(book.width * scale), height: Math.round(book.height * scale) }
  if (surface.width !== pixels.width || surface.height !== pixels.height) Object.assign(surface, pixels)
  const offset = { x: box.left - book.left, y: box.top - book.top }

  // With two pages, the back of the turning page is the left page of the spread after it: going back, the one showing
  // now; going forward, the next, worked out now (see spreadAfter). Either is pictured before the page turns: a still
  // picture is far quicker to turn over each frame than a live view of the copy. Without a copy of its chapter ready,
  // or should Readium turn somewhere else after all, it's paper.
  let back = false
  const backs = placeBack(page)
  const after = spread && forward ? spreadAfter(frame, navigator, ltr) : null
  if (spread) back = forward ? !!after && showBack(after.wnd, after.scrollLeft) : showBack(frame)

  /** The pictures' styles, set by animations of their own once they're pictured. */
  let pictures: { page: KeyframeEffect; back: KeyframeEffect } | null = null
  let shown = forward ? 0 : 1
  /** Shows the page curled `progress` of the way over. */
  const show = (progress: number) => {
    shown = progress
    const flat = curlAt(layout, progress)
    const curl = flat && (ltr ? flat : mirror(flat, box.width))
    if (pictures) {
      // On top of the other page's picture, cut away where it's lifted.
      const pageStyle = { zIndex: '1', clipPath: clipPath(curl, box.width, box.height, spread) }
      pictures.page.setKeyframes([pageStyle, pageStyle])
      const placed = curl && back ? backPlacement(curl, pageBox) : null
      const backStyle = placed ? { transform: placed.transform, clipPath: placed.clip, opacity: '1' } : { opacity: '0' }
      pictures.back.setKeyframes([backStyle, backStyle])
    }
    context.setTransform(scale, 0, 0, scale, 0, 0)
    context.clearRect(0, 0, book.width, book.height)
    // The shading fades as the page lands on the one beside it, where its back lies as that page; with one page, the
    // back fades as it leaves.
    const opacity = Math.min(1, (1 - progress) / (spread ? 0.15 : 0.2))
    if (curl && opacity > 0) drawCurl(context, curl, offset, opacity, paper, ink, back)
  }
  show(shown)

  // The parts pictured, named on themselves; the paper grain's stand-in shown in place of the page's own, so it's
  // pictured over the turning page too; and Readium's fading in of a chapter's frame stopped (the page under the
  // turning one shows straight away).
  const paperGrain = grainElement()
  const named = [
    // Named by the way it turns, so the stylesheet has the turning page on top, and the page before hidden going back
    // until it curls in, from the first frame (see styles.css).
    [holder, forward ? 'reader-page-forward' : 'reader-page-backward'],
    [backs, 'reader-page-back'],
    [surface, 'reader-page-curl'],
    [paperGrain, 'reader-page-grain'],
  ] as const
  for (const [element, name] of named) element.style.viewTransitionName = name
  surface.style.display = 'block'
  paperGrain.style.display = 'block'
  document.body.classList.add('page-turning')
  holder.classList.add('page-turning')

  const id = ++latest
  turning = true
  animating = true
  let settled = false
  // The page is pictured before it turns, and the turn starts as soon as it has been. Readium needs the browser to draw
  // frames to turn it, which it doesn't do while waiting for the transition's change, so that's over at once: the page
  // after is a live view of the book, which turns under the picture before, held still until Readium's done.
  const transition = document.startViewTransition(() => {
    // The back's picture is taken; it isn't a live view after that, which would be drawn anew every frame.
    backs.style.removeProperty('view-transition-name')
    hideBack()
    turn((moved) => {
      turning = false
      if (!settled && id === latest) {
        if (moved) curlOver()
        else transition.skipTransition()
      }
      const next = waiting
      waiting = null
      next?.()
    })
  })
  let started = false
  function curlOver() {
    started = true
    // Readium turned where it was expected to, or the back pictured is the wrong page, and is paper instead.
    if (back && after) {
      const landed = frameOf()
      const scrollLeft = landed?.document.scrollingElement?.scrollLeft
      back = landed?.document === after.wnd.document && scrollLeft !== undefined && Math.abs(scrollLeft - after.scrollLeft) < 2
    }
    const start = performance.now()
    const step = (now: number) => {
      if (settled || id !== latest) return
      const t = Math.min(1, (now - start) / DURATION_MS)
      // Easing in and out, as a hand lifts the page and lays it down.
      const progress = (1 - Math.cos(Math.PI * t)) / 2
      show(forward ? progress : 1 - progress)
      if (t < 1) requestAnimationFrame(step)
      else transition.skipTransition()
    }
    requestAnimationFrame(step)
  }
  /**
   * This turn's animations of the pictures. They're cancelled when it ends: they're found by the pictures' names, so
   * left in place they'd take hold of the next turn's pictures too, as this one left them.
   */
  const made: Animation[] = []
  transition.ready
    .then(() => {
      if (settled || id !== latest) return
      const root = document.documentElement
      // Kept (not cleared away as finished), holding whatever they're given, until this turn ends.
      const animate = (pseudoElement: string, style: Keyframe) => {
        const animation = root.animate([style, style], { pseudoElement, duration: 1, fill: 'forwards' })
        animation.persist()
        made.push(animation)
        return animation.effect as KeyframeEffect
      }
      // The page curls no further than the book's area, under the bars.
      animate('::view-transition', { clipPath: `inset(${book.top}px 0 ${window.innerHeight - book.bottom}px 0)` })
      // Going forward the page leaving curls over, so it's on top; going back, the page before curls back over.
      pictures = {
        page: animate(forward ? '::view-transition-old(reader-page-forward)' : '::view-transition-new(reader-page-backward)', { zIndex: '1' }),
        back: animate('::view-transition-old(reader-page-back)', { opacity: '0' }),
      }
      show(shown)
    })
    .catch(() => {})
  void transition.finished.finally(() => {
    settled = true
    for (const animation of made) animation.cancel()
    if (id !== latest) return
    for (const [element] of named) element.style.removeProperty('view-transition-name')
    surface.style.removeProperty('display')
    paperGrain.style.removeProperty('display')
    document.body.classList.remove('page-turning')
    holder.classList.remove('page-turning')
    context.clearRect(0, 0, surface.width, surface.height)
    hideBack()
    finishedTurning()
    // Ready for the next turn: a copy of the chapter now showing, if it's a new one.
    prepareBackSoon(frameOf())
  })
  // Readium always answers, but should it not, the page isn't held still for long; nor, should the animation stop
  // (its frames aren't drawn in a hidden tab), does the transition wait for it.
  window.setTimeout(() => {
    if (!settled && id === latest && !started) transition.skipTransition()
  }, HOLD_MS)
  window.setTimeout(() => {
    if (!settled && id === latest) transition.skipTransition()
  }, HOLD_MS + DURATION_MS * 2)
}

/**
 * Makes copies for the back of turning pages (see pageBack.ts) of the chapter in the frame, and those Readium has ready
 * either side of it, when the browser's next idle (each is laid out again), unless pages turn straight away.
 */
export function prepareBackSoon(wnd: Window | null) {
  if (!wnd || storedPageTurn() === 'instant' || !document.startViewTransition) return
  const idle = window.requestIdleCallback ?? ((run: () => void) => window.setTimeout(run, 200))
  idle(
    () => {
      const frames = [...(wnd.frameElement?.parentElement?.querySelectorAll('iframe') ?? [])]
      const others = frames.map((frame) => frame.contentWindow).filter((other) => other && other !== wnd && other.document.body)
      // The chapter showing last, as the copy used most recently.
      for (const other of [...others, wnd]) prepareBack(other)
    },
    { timeout: 1000 },
  )
}

/**
 * Where the page will be once turned forward, with two side by side: the next spread of the chapter in the frame (as
 * far as it goes, as Readium turns), or at the chapter's end (or a blank spread there), the start of the next chapter's
 * frame (one Readium has ready). Null if that frame isn't ready.
 */
function spreadAfter(frame: Window, navigator: EpubNavigator, ltr: boolean): { wnd: Window; scrollLeft: number } | null {
  const scroller = frame.document.scrollingElement
  if (!scroller) return null
  const width = frame.innerWidth
  const at = Math.abs(scroller.scrollLeft)
  const furthest = scroller.scrollWidth - width
  if (furthest - at > 1) {
    const next = Math.min(at + width, furthest)
    const scrollLeft = ltr ? next : -next
    // A blank last spread is turned past, on to the next chapter, as Readium is asked to (see wholeTurn in ReaderPage).
    if (furthest - next > 1 || blankAt(frame, scrollLeft) !== true) return { wnd: frame, scrollLeft }
  }
  const { readingOrder } = navigator.publication
  const index = readingOrder.findIndexWithHref(navigator.currentLocator.href.split('#')[0])
  const href = readingOrder.items[index + 1]?.href
  if (!href) return null
  // Each chapter's frame has its address as its <base>.
  for (const other of frame.frameElement?.parentElement?.querySelectorAll('iframe') ?? []) {
    const base = other.contentDocument?.querySelector('base')?.getAttribute('href')
    if (other.contentWindow && base && (base === href || base.endsWith(`/${href}`))) return { wnd: other.contentWindow, scrollLeft: 0 }
  }
  return null
}

/** The paper grain's stand-in while a page turns (see styles.css), made the first time. */
function grainElement() {
  if (!grain || !grain.isConnected) {
    grain = document.createElement('div')
    grain.className = 'reader-page-grain'
    grain.setAttribute('aria-hidden', 'true')
    document.body.append(grain)
  }
  return grain
}

/** The canvas's drawing context, making the canvas the first time. */
function canvasContext() {
  if (!canvas || !canvas.isConnected) {
    canvas = document.createElement('canvas')
    canvas.className = 'reader-page-curl'
    canvas.setAttribute('aria-hidden', 'true')
    document.body.append(canvas)
  }
  return canvas.getContext('2d')
}
