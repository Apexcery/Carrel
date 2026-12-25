package uk.co.zenithal.carrel.reader

import kotlinx.coroutines.launch
import uk.co.zenithal.carrel.AppContainer
import uk.co.zenithal.carrel.data.SESSION_BREAK_MS
import uk.co.zenithal.carrel.data.SavedSession
import java.time.Instant
import java.time.ZoneId
import java.util.UUID

/** The clock stops this long after a page turn, until the next. */
private const val IDLE_MS = 10 * 60_000L

/**
 * Times the reading of one book, in one or more sessions, as on the website (web/src/reader/sessions.ts). It runs while
 * the book is on screen and its pages are being turned. `session` is the one under way, carried on from `recent` after a
 * short break.
 */
internal class SessionClock(private val userId: String, private val bookId: Long, recent: SavedSession?) {
    var session: SavedSession? = recent
        private set
    private var onScreen = false
    /** What's been counted up to; null while the clock is stopped. */
    private var countedTo: Long? = null
    private var turnedAt = 0L
    private var progression: Double? = null
    /** Whether a page has been turned in this session: until then, moving elsewhere is finding the place to start. */
    private var turned = recent != null

    /** The reader is at a new place: `forward` when they've turned one page on. */
    fun arrived(at: Double, forward: Boolean, now: Long) {
        if (!onScreen) return
        count(now)
        val session = begin(progression.takeIf { forward } ?: at, now)
        this.session = session.copy(endProgression = at, startProgression = if (turned || forward) session.startProgression else at)
        if (forward) turned = true
        progression = at
    }

    /** The book has come on screen (again). */
    fun resume(now: Long) {
        if (onScreen) return
        onScreen = true
        progression?.let { begin(it, now) }
    }

    /** The book has gone off screen: closed, the phone locked, or another app opened. */
    fun pause(now: Long) {
        count(now)
        countedTo = null
        onScreen = false
    }

    /** Takes in the time read up to now. */
    fun count(now: Long) {
        val from = countedTo ?: return
        // The phone's clock was put back: carry on from its new time.
        if (now < from) {
            countedTo = now
            turnedAt = now
            return
        }
        val until = minOf(now, turnedAt + IDLE_MS)
        if (until <= from) return
        session = session?.let { it.copy(readMs = it.readMs + until - from, lastReadAt = until) }
        countedTo = until
    }

    /** Starts the clock, in a new session if the last has ended. */
    private fun begin(at: Double, now: Long): SavedSession {
        countedTo = now
        turnedAt = now
        session?.takeIf { now - it.lastReadAt <= SESSION_BREAK_MS }?.let { return it }
        turned = false
        return SavedSession(
            id = UUID.randomUUID().toString(),
            userId = userId,
            bookId = bookId,
            startedAt = now,
            startedOn = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate().toString(),
            lastReadAt = now,
            readMs = 0,
            startProgression = at,
            endProgression = at,
        ).also { session = it }
    }
}

/**
 * Keeps the open book's reading sessions on the phone as they go, so Android closing the app loses next to nothing, and
 * has them sent on leaving. Nothing is kept until `record`.
 */
class SessionRecorder private constructor(private val container: AppContainer, private val clock: SessionClock) {
    private var recording = false
    private var running = false

    /** Keeps the time read, from when the book opened: once it's known to be one the reader is reading. */
    fun record() {
        recording = true
        save()
    }

    fun arrived(progression: Double, forward: Boolean) {
        if (!running) return
        clock.arrived(progression, forward, System.currentTimeMillis())
        save()
    }

    /** Every so often while the book is on screen, so that a page read for a while counts before it's turned. */
    fun tick() {
        if (!running) return
        clock.count(System.currentTimeMillis())
        save()
    }

    fun resume() {
        running = true
        clock.resume(System.currentTimeMillis())
    }

    fun pause() {
        // Paused already, to hand over to a newer version of the book, which carries on the same session: nothing here
        // may be saved over it.
        if (!running) return
        running = false
        clock.pause(System.currentTimeMillis())
        save(send = true)
    }

    private fun save(send: Boolean = false) {
        val session = clock.session?.takeIf { recording && it.readMs > 0 } ?: return
        container.scope.launch {
            container.sessions.save(session)
            if (send && container.sessions.areWaiting()) container.outbox.schedule()
        }
    }

    companion object {
        suspend fun open(container: AppContainer, userId: String, bookId: Long): SessionRecorder {
            val recent = container.sessions.recent(userId, bookId, System.currentTimeMillis())
            return SessionRecorder(container, SessionClock(userId, bookId, recent))
        }
    }
}
