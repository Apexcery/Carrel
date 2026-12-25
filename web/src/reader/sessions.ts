// Time spent reading, as in the Android app (reader/SessionClock.kt and data/Sessions.kt). Each session is kept in this
// browser as it goes, so closing the tab (or losing it) loses next to nothing, and sent to Carrel from there.
import { ApiError, apiSend } from '../api'

/** The clock stops this long after a page turn, until the next. */
const IDLE_MS = 10 * 60_000
/** Coming back sooner than this after the clock stopped carries on the same session. */
const BREAK_MS = 15 * 60_000
/** Sessions shorter than this are opening a book to check something. */
const SHORTEST_MS = 60_000

const KEY = 'carrel-reading-session:'

interface SavedSession {
  id: string
  userId: string
  bookId: number
  startedAt: number
  /** The date it started here, as reading dates go by. */
  startedOn: string
  /** When the clock last ran. */
  lastReadAt: number
  /** Time read, without the pauses. */
  readMs: number
  startProgression: number
  endProgression: number
  /** How much of the time read Carrel has. */
  sentMs: number
}

/** Times the reading of one book, in one or more sessions. Nothing is kept until `record`. */
export class ReadingSessions {
  private readonly userId: string
  private readonly bookId: number
  private recording = false
  private session: SavedSession | null
  /** What's been counted up to; null while the tab is in the background, or nothing has been shown yet. */
  private countedTo: number | null = null
  private turnedAt = 0
  private progression: number | null = null
  /** Whether a page has been turned in this session: until then, moving elsewhere is finding the place to start. */
  private turned: boolean

  constructor(userId: string, bookId: number, now = Date.now()) {
    this.userId = userId
    this.bookId = bookId
    // Closed and opened again after a short break.
    this.session = savedSessions().find((s) => s.userId === userId && s.bookId === bookId && now - s.lastReadAt <= BREAK_MS) ?? null
    this.turned = this.session !== null
  }

  /** Keeps and sends the time read, from when the book opened: once it's known to be one the reader is reading. */
  record() {
    this.recording = true
    this.save()
  }

  /** The reader is at a new place: `forward` when they've turned one page on. */
  arrived(progression: number, forward: boolean, now = Date.now()) {
    if (document.visibilityState === 'hidden') {
      // Opened in a background tab: the clock starts from here once it's looked at.
      this.progression = progression
      return
    }
    this.count(now)
    this.begin(forward && this.progression !== null ? this.progression : progression, now)
    if (!this.turned && !forward) this.session!.startProgression = progression
    this.turned ||= forward
    this.progression = progression
    this.session!.endProgression = progression
    this.save()
  }

  /** The tab has gone to the background, or is closing. Resolves once what's been read is sent, or can't be. */
  pause(now = Date.now()): Promise<void> {
    this.count(now)
    this.countedTo = null
    this.save()
    return this.send(true)
  }

  /** The tab is back. */
  resume(now = Date.now()) {
    if (this.progression !== null && this.countedTo === null) this.begin(this.progression, now)
  }

  /** Every so often while the book is open, so that a page read for a while counts before it's turned. */
  tick(now = Date.now()) {
    this.count(now)
    this.save()
    void this.send(false)
  }

  /** Starts the clock, in a new session if the last has ended. */
  private begin(progression: number, now: number) {
    if (this.session && now - this.session.lastReadAt > BREAK_MS) this.session = null
    if (!this.session) {
      this.turned = false
      this.session = {
        id: crypto.randomUUID(),
        userId: this.userId,
        bookId: this.bookId,
        startedAt: now,
        startedOn: new Date(now).toLocaleDateString('en-CA'),
        lastReadAt: now,
        readMs: 0,
        startProgression: progression,
        endProgression: progression,
        sentMs: 0,
      }
    }
    this.countedTo = now
    this.turnedAt = now
  }

  private count(now: number) {
    if (!this.session || this.countedTo === null) return
    // The clock was put back: carry on from its new time.
    if (now < this.countedTo) {
      this.countedTo = now
      this.turnedAt = now
      return
    }
    const until = Math.min(now, this.turnedAt + IDLE_MS)
    if (until <= this.countedTo) return
    this.session.readMs += until - this.countedTo
    this.session.lastReadAt = until
    this.countedTo = until
  }

  private save() {
    if (this.recording && this.session && this.session.readMs > 0) store(this.session)
  }

  private async send(closing: boolean) {
    const session = this.session
    if (!this.recording || !session || (await sendSession(session, closing))) return
    // Turned off, or the book's gone from the library: nothing more to record.
    this.recording = false
    localStorage.removeItem(KEY + session.id)
  }
}

/** Sends the sessions left from before, e.g. read without a connection, and forgets those that are done with. */
export async function sendSavedSessions(userId: string, now = Date.now()) {
  keepOnlySessionsOf(userId)
  for (const session of savedSessions()) {
    const kept = await sendSession(session, false)
    const over = now - session.lastReadAt > BREAK_MS
    if (!kept || (over && (session.readMs < SHORTEST_MS || session.sentMs >= session.readMs))) localStorage.removeItem(KEY + session.id)
  }
}

/** Forgets every session but this reader's (all of them, when signed out), so they're never sent as anyone else's. */
export function keepOnlySessionsOf(userId: string | null) {
  for (const session of savedSessions()) {
    if (session.userId !== userId) localStorage.removeItem(KEY + session.id)
  }
}

/** Sends what Carrel doesn't have of a session; false if Carrel won't take it. */
async function sendSession(session: SavedSession, closing: boolean): Promise<boolean> {
  const { readMs } = session
  if (readMs < SHORTEST_MS || readMs <= session.sentMs) return true
  try {
    await apiSend(
      'PUT',
      `/library/books/${session.bookId}/sessions/${session.id}`,
      {
        startedAt: new Date(session.startedAt).toISOString(),
        startedOn: session.startedOn,
        lastReadAt: new Date(session.lastReadAt).toISOString(),
        seconds: Math.floor(readMs / 1000),
        startProgression: unit(session.startProgression),
        endProgression: unit(session.endProgression),
      },
      // Lets it finish after the tab closes.
      { keepalive: closing },
    )
  } catch (error) {
    return !(error instanceof ApiError && [400, 404, 409].includes(error.status))
  }
  session.sentMs = Math.max(session.sentMs, readMs)
  // It may have gone on since, or been forgotten by signing out.
  const saved = savedSessions().find((s) => s.id === session.id)
  if (saved) store({ ...saved, sentMs: session.sentMs })
  return true
}

const unit = (progression: number) => Math.min(1, Math.max(0, progression))

function savedSessions(): SavedSession[] {
  try {
    return Object.keys(localStorage)
      .filter((key) => key.startsWith(KEY))
      .map((key) => JSON.parse(localStorage.getItem(key)!) as SavedSession)
  } catch {
    return []
  }
}

function store(session: SavedSession) {
  try {
    localStorage.setItem(KEY + session.id, JSON.stringify(session))
  } catch {
    // Kept for this visit only.
  }
}
