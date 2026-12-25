// Where a bookmark is in a chapter, found again however the text flows: by the page's first words, or its picture. The
// Android app does the same (reader/BookmarkPlace.kt); keep the two in step, as they open each other's bookmarks.
import { screensOf } from './pages'

/** The parts of a Readium Locator (JSON) that a bookmark's place is kept in. */
export interface PlaceJson {
  href: string
  title?: string
  locations?: { progression?: number; totalProgression?: number; cssSelector?: string }
  text?: { before?: string; highlight?: string; after?: string }
}

/**
 * A bookmark's chapter file as saved: escaped, as the app has it (and a Locator should), where the website's reader has
 * the file's plain name.
 */
export const savedHref = (href: string) => encodeURI(href).replace(/[?#]/g, encodeURIComponent)

/** A saved bookmark's place, with its chapter file's plain name; null if it can't be read. */
export function readPlace(locator: string): PlaceJson | null {
  try {
    const place = JSON.parse(locator) as PlaceJson
    return { ...place, href: decodeURIComponent(place.href) }
  } catch {
    return null
  }
}

/** How much of the text is kept with a bookmark, and how much either side to tell it apart from the same words elsewhere. */
const WORDS = 64
const EITHER_SIDE = 32

/** A chapter's text, with where each of its text nodes starts in it, and where bookmarks' words have been found. */
interface ChapterText {
  text: string
  nodes: { node: Node; start: number }[]
  found: Map<string, number>
}

const texts = new WeakMap<Document, ChapterText>()

function chapterText(doc: Document): ChapterText {
  let chapter = texts.get(doc)
  if (!chapter) {
    const nodes: ChapterText['nodes'] = []
    const walker = doc.createTreeWalker(doc.body, NodeFilter.SHOW_TEXT | NodeFilter.SHOW_CDATA_SECTION)
    let text = ''
    for (let node = walker.nextNode(); node; node = walker.nextNode()) {
      nodes.push({ node, start: text.length })
      text += node.textContent ?? ''
    }
    chapter = { text, nodes, found: new Map() }
    texts.set(doc, chapter)
  }
  return chapter
}

/** Words, not spaces or the zero-width space on Readium's blank pages. */
const VISIBLE = /[^\s\u200b\ufeff]/

/** Whether something starts on the screen showing (the width is rounded, hence the pixel to spare). */
const startsOn = (wnd: Window, rect: DOMRect) => rect.width > 0 && rect.height > 0 && rect.left > -1 && rect.left < wnd.innerWidth - 1

/** Where a picture is: where most of it is, as it can be cut, leaving a sliver at the foot of the column before. */
const pictureRect = (picture: Element) => [...picture.getClientRects()].sort((a, b) => b.height - a.height)[0] as DOMRect | undefined

function letterRect({ nodes }: ChapterText, doc: Document, at: number): DOMRect | undefined {
  let low = 0
  let high = nodes.length - 1
  while (low < high) {
    const middle = Math.ceil((low + high) / 2)
    if (nodes[middle].start <= at) low = middle
    else high = middle - 1
  }
  const { node, start } = nodes[low]
  const range = doc.createRange()
  range.setStart(node, at - start)
  range.setEnd(node, at - start + 1)
  return range.getClientRects()[0]
}

/**
 * The page showing: how far through the chapter it is, with its first words (and a little either side), or on a page
 * without any, its first picture. The words can run on over the page's end.
 */
export function pagePlace(wnd: Window): Pick<PlaceJson, 'text'> & { locations: { progression: number; cssSelector?: string } } {
  const doc = wnd.document
  const scroller = doc.scrollingElement!
  const progression = Math.abs(scroller.scrollLeft) / scroller.scrollWidth
  const { text, nodes } = chapterText(doc)
  const range = doc.createRange()
  for (const { node, start } of nodes) {
    const words = node.textContent ?? ''
    if (!VISIBLE.test(words)) continue
    range.selectNodeContents(node)
    if (![...range.getClientRects()].some((rect) => startsOn(wnd, rect))) continue
    for (let i = 0; i < words.length; i++) {
      if (!VISIBLE.test(words[i])) continue
      range.setStart(node, i)
      range.setEnd(node, i + 1)
      const rect = range.getClientRects()[0]
      if (!rect || !startsOn(wnd, rect)) continue
      const at = start + i
      return {
        locations: { progression },
        text: {
          before: text.slice(Math.max(0, at - EITHER_SIDE), at),
          highlight: text.slice(at, at + WORDS),
          after: text.slice(at + WORDS, at + WORDS + EITHER_SIDE),
        },
      }
    }
  }
  for (const picture of doc.querySelectorAll('img, svg, image, video')) {
    const rect = pictureRect(picture)
    if (rect && startsOn(wnd, rect)) return { locations: { progression, cssSelector: selectorOf(picture) } }
  }
  return { locations: { progression } }
}

/** A selector for just this element, by its place in the chapter. */
function selectorOf(element: Element) {
  const steps: string[] = []
  for (let at = element; at.parentElement && at !== at.ownerDocument.body; at = at.parentElement) {
    steps.unshift(`:nth-child(${[...at.parentElement.children].indexOf(at) + 1})`)
  }
  return ['body', ...steps].join(' > ')
}

/**
 * Whether a bookmark in the chapter showing is on the screen showing. In a copy of the book without its words or
 * picture, it's where it was by how far through the chapter it is.
 */
export function isOnPage(wnd: Window, place: PlaceJson): boolean {
  const doc = wnd.document
  const scroller = doc.scrollingElement
  if (!scroller || !screensOf(wnd)) return false
  const at = place.text?.highlight ? wordsAt(chapterText(doc), place) : -1
  let rect: DOMRect | undefined
  if (at >= 0) {
    rect = letterRect(chapterText(doc), doc, at)
  } else if (place.locations?.cssSelector) {
    const picture = doc.querySelector(place.locations.cssSelector)
    rect = picture ? pictureRect(picture) : undefined
  }
  if (rect && rect.width > 0) return startsOn(wnd, rect)
  const left = (place.locations?.progression ?? 0) * scroller.scrollWidth - Math.abs(scroller.scrollLeft)
  return left > -1 && left < wnd.innerWidth - 1
}

/** Where the bookmark's words start in the chapter's text (the nearest to its place, if they're there twice), or -1. */
function wordsAt({ text, found }: ChapterText, place: PlaceJson): number {
  const { before = '', highlight = '', after = '' } = place.text ?? {}
  const expected = (place.locations?.progression ?? 0) * text.length
  const key = [before, highlight, after, expected].join('\n')
  const known = found.get(key)
  if (known !== undefined) return known
  const nearest = (words: string, offset: number) => {
    let best = -1
    for (let i = text.indexOf(words); i >= 0; i = text.indexOf(words, i + 1)) {
      if (best < 0 || Math.abs(i + offset - expected) < Math.abs(best - expected)) best = i + offset
    }
    return best
  }
  let at = nearest(before + highlight + after, before.length)
  if (at < 0) at = nearest(highlight, 0)
  found.set(key, at)
  return at
}

/** The words shown for a bookmark in the list, in one line, ending at a whole word; null for a picture. */
export function bookmarkWords(place: PlaceJson): string | null {
  const words = place.text?.highlight?.replace(/\s+/g, ' ').trim()
  if (!words) return null
  // All of the chapter's last words, or cut off.
  if (!place.text?.after) return words
  const whole = /^\s/.test(place.text.after) || /\s$/.test(place.text.highlight ?? '') ? words : words.replace(/\s+\S*$/, '')
  return `${whole.replace(/[\s,;:.–—-]+$/, '')}…`
}
