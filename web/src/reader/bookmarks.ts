// The bookmarks in a book: kept in Carrel for a book linked to one while signed in, for every device, and otherwise in
// this browser, until the book is next opened linked and signed in, when they move to Carrel.
import { ApiError, apiGet, apiSend } from '../api'
import { browserBook, saveBrowserBookmarks, type BrowserBook } from '../browserBooks'

/** A marked page: its place, a Readium Locator (JSON) with its chapter's title and first words, and how far through the book. */
export interface Bookmark {
  id: string
  locator: string
  progression: number
  createdAt: string
}

/** The most bookmarks a book can have, as the API has it (Bookmark.MaxPerBook). */
const MOST = 200

export class Bookmarks {
  private readonly book: BrowserBook
  /** The Carrel book they're saved to, once it's been reached; until then new ones wait in the browser. */
  private bookId: number | null = null
  private saved: Bookmark[] = []
  private listeners = new Set<() => void>()
  /** One change to Carrel at a time, in order. */
  private queue: Promise<unknown> = Promise.resolve()
  /** All the book's bookmarks, in book order, and what went wrong with the last change, if anything. */
  state: { list: Bookmark[]; error: string | null }

  constructor(book: BrowserBook) {
    this.book = book
    this.state = { list: this.merged(), error: null }
  }

  subscribe = (listener: () => void) => {
    this.listeners.add(listener)
    return () => void this.listeners.delete(listener)
  }

  snapshot = () => this.state

  /** Fetches the bookmarks from Carrel, once the book is in the library, and moves any waiting in the browser there. */
  connect(bookId: number) {
    return this.run(async () => {
      try {
        this.saved = await apiGet<Bookmark[]>(this.path(bookId))
      } catch {
        // Most likely no connection: the ones in the browser are used, and wait there.
        return
      }
      this.bookId = bookId
      this.changed()
      for (const bookmark of this.waiting()) await this.send(bookmark)
    })
  }

  /** Marks a page. It's kept in the browser first, so it isn't lost if Carrel can't be reached. */
  add(locator: string, progression: number) {
    if (this.state.list.length >= MOST) {
      this.changed(`You can keep up to ${MOST} bookmarks in a book.`)
      return
    }
    const bookmark = { id: crypto.randomUUID(), locator, progression: Math.min(1, Math.max(0, progression)), createdAt: new Date().toISOString() }
    try {
      saveBrowserBookmarks(this.book.id, [...this.waiting(), bookmark])
    } catch {
      this.changed('This browser couldn’t keep the bookmark. It may be out of space.')
      return
    }
    this.changed()
    void this.run(() => this.send(bookmark))
  }

  remove(bookmark: Bookmark) {
    if (this.waiting().some((b) => b.id === bookmark.id)) this.forget(bookmark)
    const before = this.saved
    this.saved = before.filter((b) => b.id !== bookmark.id)
    this.changed()
    void this.run(async () => {
      if (this.bookId === null) return
      try {
        await apiSend('DELETE', `${this.path(this.bookId)}/${bookmark.id}`)
      } catch (error) {
        // Removed already, on another device, or never sent.
        if (error instanceof ApiError && error.status === 404) return
        this.saved = [...this.saved.filter((b) => b.id !== bookmark.id), bookmark]
        this.changed(`The bookmark couldn’t be removed. ${error instanceof Error ? error.message : ''}`.trim())
      }
    })
  }

  dismissError() {
    this.changed()
  }

  /** Saves a bookmark waiting in the browser to Carrel; it stays if that fails, for the next time the book is opened. */
  private async send(bookmark: Bookmark) {
    const isWaiting = () => this.waiting().some((b) => b.id === bookmark.id)
    if (this.bookId === null || !isWaiting()) return
    try {
      const saved = await apiSend<Bookmark>('PUT', `${this.path(this.bookId)}/${bookmark.id}`, {
        locator: bookmark.locator,
        progression: bookmark.progression,
        createdAt: bookmark.createdAt,
      })
      // Removed while it was being sent: that goes to Carrel next.
      if (!isWaiting()) return
      this.saved = [...this.saved, saved]
      this.forget(bookmark)
      this.changed()
    } catch (error) {
      // Turned away for good, as the book has too many: from another device, or as they move to Carrel.
      if (error instanceof ApiError && error.status === 400) this.changed(error.message)
    }
  }

  private waiting() {
    return browserBook(this.book.id)?.bookmarks ?? []
  }

  private forget(bookmark: Bookmark) {
    saveBrowserBookmarks(
      this.book.id,
      this.waiting().filter((b) => b.id !== bookmark.id),
    )
  }

  private merged() {
    const waiting = this.waiting()
    return [...this.saved.filter((b) => !waiting.some((w) => w.id === b.id)), ...waiting].sort(
      (a, b) => a.progression - b.progression || Date.parse(a.createdAt) - Date.parse(b.createdAt),
    )
  }

  private changed(error: string | null = null) {
    this.state = { list: this.merged(), error }
    for (const listener of this.listeners) listener()
  }

  private run<T>(task: () => Promise<T>): Promise<T> {
    const next = this.queue.then(task, task)
    this.queue = next.catch(() => {})
    return next
  }

  private path(bookId: number) {
    return `/library/books/${bookId}/bookmarks`
  }
}
