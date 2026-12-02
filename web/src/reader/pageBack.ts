// The back of a page turning with two side by side: as in a book, the left page of the spread after it. The browser only
// pictures what's on screen, so a copy of the chapter's frame is kept off screen, laid out the same, and put at the page
// wanted while a page turns. The copy is the chapter's document as Readium left it (its styles, and the reader's
// settings on its root), in a frame that runs no scripts.
import { screenIsBlank } from './pages'

interface Copy {
  /** The chapter's document it copies, and how that was laid out (see `layoutOf`). */
  source: Document
  layout: string
  frame: HTMLIFrameElement
  ready: boolean
}

/** The copies, the most recently used last; a few chapters' worth (the one being read and those either side). */
const copies: Copy[] = []
const KEEP = 3

/** The element the copies are in, which is pictured, over the page, while a page turns (see styles.css). */
let holder: HTMLDivElement | null = null

/**
 * The frame's size, exactly: not innerWidth, which is rounded, and a fraction of a pixel out adds up over a long chapter
 * until the copy's pages fall in different places.
 */
function sizeOf(wnd: Window) {
  const box = wnd.frameElement?.getBoundingClientRect()
  return { width: box?.width || wnd.innerWidth, height: box?.height || wnd.innerHeight }
}

/** What a chapter's layout depends on: the frame's size, and the reader's settings (on its root, from Readium). */
function layoutOf(wnd: Window) {
  const { width, height } = sizeOf(wnd)
  return [width, height, wnd.document.documentElement.getAttribute('style') ?? ''].join('|')
}

/** Whether the chapter in the frame shows two pages side by side, the only time the back of a turning page is printed. */
function sideBySide(wnd: Window) {
  return wnd.getComputedStyle(wnd.document.documentElement).columnCount === '2'
}

function holderElement() {
  if (!holder || !holder.isConnected) {
    holder = document.createElement('div')
    holder.className = 'reader-page-back'
    holder.setAttribute('aria-hidden', 'true')
    document.body.append(holder)
  }
  return holder
}

/** Makes a copy of the chapter in the frame, unless there's one already as it's laid out now. */
export function prepareBack(wnd: Window | null) {
  if (!wnd || !sideBySide(wnd)) return
  const doc = wnd.document
  const layout = layoutOf(wnd)
  const existing = copies.find((copy) => copy.source === doc && copy.layout === layout)
  if (existing) {
    copies.splice(copies.indexOf(existing), 1)
    copies.push(existing)
    return
  }
  // An older copy of the same chapter (before the settings changed, say) is replaced, as are those of closed chapters.
  for (const copy of copies.filter((c) => c.source === doc || !c.source.defaultView)) remove(copy)

  let text: string
  try {
    text = new XMLSerializer().serializeToString(doc)
  } catch {
    return
  }
  const url = URL.createObjectURL(new Blob([text], { type: doc.contentType || 'application/xhtml+xml' }))
  const frame = document.createElement('iframe')
  // Same origin, to scroll it; no scripts, so Readium's own in the chapter don't run a second time.
  frame.sandbox.value = 'allow-same-origin'
  frame.tabIndex = -1
  const size = sizeOf(wnd)
  frame.style.width = `${size.width}px`
  frame.style.height = `${size.height}px`
  const copy: Copy = { source: doc, layout, frame, ready: false }
  frame.addEventListener(
    'load',
    () => {
      URL.revokeObjectURL(url)
      // Ready once its fonts have arrived, so it's laid out as the chapter is.
      void (frame.contentDocument?.fonts.ready ?? Promise.resolve()).then(() => {
        copy.ready = true
      })
    },
    { once: true },
  )
  frame.src = url
  // On screen, behind the page, so the browser keeps it drawn and it's ready the moment a page turns (one off screen
  // can be left undrawn until it's needed, and show nothing for the first moments of the turn).
  if (wnd.frameElement) placeBack(wnd.frameElement.getBoundingClientRect())
  holderElement().append(frame)
  copies.push(copy)
  while (copies.length > KEEP) remove(copies[0])
}

function remove(copy: Copy) {
  copy.frame.remove()
  copies.splice(copies.indexOf(copy), 1)
}

/** Puts the copies where the page is, at `page` in the window (behind it, see styles.css); the element they're in. */
export function placeBack(page: DOMRect): HTMLElement {
  const box = holderElement()
  Object.assign(box.style, { left: `${page.left}px`, top: `${page.top}px`, width: `${page.width}px`, height: `${page.height}px` })
  return box
}

/**
 * Shows the copy of the chapter in the frame, at `scrollLeft` (by default, where the frame is now); false if there
 * isn't one ready as the chapter's laid out now, or it can't show that page as the frame would.
 */
export function showBack(wnd: Window, scrollLeft?: number): boolean {
  const copy = copies.find((c) => c.source === wnd.document && c.layout === layoutOf(wnd) && c.ready)
  const copied = copy?.frame.contentDocument
  const scroller = copied?.scrollingElement
  const from = wnd.document.scrollingElement
  if (!copy || !copied || !scroller || !from) return false
  // Readium adds blank pages to the end of a chapter so two side by side end evenly, and takes them away again as the
  // chapter settles, perhaps since the copy was made: the copy gets the same, or its last pages fall short of the
  // chapter's, and show the page before.
  const blanks = (doc: Document) => [...doc.querySelectorAll("div[id^='readium-virtual-page']")]
  if (blanks(copied).length !== blanks(wnd.document).length) {
    for (const blank of blanks(copied)) blank.remove()
    for (const blank of blanks(wnd.document)) copied.body.append(copied.importNode(blank, true))
  }
  // Where the frame is (or will be) exactly (scrollX is rounded); a copy that can't get there is no use.
  const target = scrollLeft ?? from.scrollLeft
  if (scroller.scrollWidth !== from.scrollWidth) return false
  scroller.scrollLeft = target
  scroller.scrollTop = from.scrollTop
  if (Math.abs(scroller.scrollLeft - target) > 1) return false
  for (const c of copies) c.frame.classList.toggle('showing', c === copy)
  return true
}

/**
 * Whether the chapter in the frame has nothing to show at `scrollLeft` (see screenIsBlank), as its copy has it there;
 * null if there's no copy that can show it.
 */
export function blankAt(wnd: Window, scrollLeft: number): boolean | null {
  if (!showBack(wnd, scrollLeft)) return null
  const view = copies.find((c) => c.frame.classList.contains('showing'))?.frame.contentWindow
  return view ? screenIsBlank(view) : null
}

/** Hides the copy shown, after a page turn; they all stay where they are, behind the page. */
export function hideBack() {
  for (const c of copies) c.frame.classList.remove('showing')
}
