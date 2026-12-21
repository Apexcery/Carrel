import { profilePath, readsFinishedIn } from './shelves'
import type { LibraryItem } from './types'

/** Books listed under Top rated. */
const TOP_RATED = 5
/** Where the banner's dismissal is kept, for each year. */
const DISMISSED_KEY = 'carrel-year-review-dismissed'

/**
 * The year Year in Review looks back on, by the device's date, or null while it's closed. It opens from 25 December to
 * 7 January: up to 31 December it shows the year that's ending, and from 1 January the year just gone.
 */
export function reviewYear(today = new Date()): number | null {
  if (today.getMonth() === 11 && today.getDate() >= 25) {
    return today.getFullYear()
  }
  if (today.getMonth() === 0 && today.getDate() <= 7) {
    return today.getFullYear() - 1
  }
  return null
}

/**
 * A goal for the year that's running, against where the reader would be by now, to the nearest book, reading at an even
 * rate to reach it. On the profile's goal, and in Year in Review until 1 January.
 */
export function goalPace(finished: number, books: number, now = new Date()): string {
  if (finished >= books) {
    return 'Goal reached'
  }
  const start = new Date(now.getFullYear(), 0, 1).getTime()
  const end = new Date(now.getFullYear() + 1, 0, 1).getTime()
  const difference = finished - Math.round((books * (now.getTime() - start)) / (end - start))
  const count = `${Math.abs(difference)} ${Math.abs(difference) === 1 ? 'book' : 'books'}`
  return difference > 0 ? `${count} ahead of schedule` : difference < 0 ? `${count} behind schedule` : 'On track'
}

/** In Year in Review: met or missed once the year is over, and until then how it's going, as on the profile. */
export function goalOutcome(finished: number, books: number, year: number, now = new Date()): string {
  if (now.getFullYear() === year) {
    return goalPace(finished, books, now)
  }
  return finished >= books ? 'Goal met' : 'Goal missed'
}

/** A reader's Year in Review, e.g. /@reader/year. */
export function yearReviewPath(username: string): string {
  return `${profilePath(username)}/year`
}

/** A book that stands out in the year, and the date its latest read that year was finished. */
export interface YearBook {
  item: LibraryItem
  finishedOn: string
}

/**
 * The parts of a reader's year that the profile's panel doesn't show. Rereads count again in the busiest month, but each
 * book appears once among the top rated, longest, and shortest. Books without a page count are left out of longest and
 * shortest, and shortest is null when it would be the same book as longest.
 */
export interface YearHighlights {
  /** The highest rated books, ties going to the book finished later. */
  topRated: YearBook[]
  longest: YearBook | null
  shortest: YearBook | null
  first: YearBook
  /** Null when it would be the same read as the first. */
  last: YearBook | null
  /** January is 0; ties go to the earlier month. */
  busiestMonth: { month: number; books: number }
}

/** Null for a year with no books finished. */
export function yearHighlights(items: LibraryItem[], year: number): YearHighlights | null {
  const reads = readsFinishedIn(items, year).sort((a, b) => a.finishedOn.localeCompare(b.finishedOn))
  if (reads.length === 0) {
    return null
  }
  // Each book once, with its latest finish that year (reads are oldest first, so later ones replace earlier ones).
  const books = [...new Map(reads.map((read) => [read.item.book.id, read])).values()]
  const withPages = books.filter((b) => b.item.book.pageCount !== null)
  const byPages = (a: YearBook, b: YearBook) => b.item.book.pageCount! - a.item.book.pageCount!
  const longest = [...withPages].sort(byPages)[0] ?? null
  const shortest = [...withPages].sort(byPages).at(-1) ?? null
  const perMonth = Array.from({ length: 12 }, (_, month) => reads.filter((r) => Number(r.finishedOn.slice(5, 7)) - 1 === month).length)
  const busiest = perMonth.indexOf(Math.max(...perMonth))

  return {
    topRated: books
      .filter((b) => b.item.entry.rating !== null)
      .sort((a, b) => b.item.entry.rating! - a.item.entry.rating! || b.finishedOn.localeCompare(a.finishedOn))
      .slice(0, TOP_RATED),
    longest,
    shortest: shortest === longest ? null : shortest,
    first: reads[0],
    last: reads.length > 1 ? reads[reads.length - 1] : null,
    busiestMonth: { month: busiest, books: perMonth[busiest] },
  }
}

/** Whether the reader dismissed the banner for this year, on this device. */
export function bannerDismissed(year: number): boolean {
  try {
    return localStorage.getItem(DISMISSED_KEY) === String(year)
  } catch {
    return false
  }
}

export function dismissBanner(year: number) {
  try {
    localStorage.setItem(DISMISSED_KEY, String(year))
  } catch {
    // Storage is off; the banner just comes back next time.
  }
}
