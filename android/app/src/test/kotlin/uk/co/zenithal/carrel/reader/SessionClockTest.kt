package uk.co.zenithal.carrel.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import uk.co.zenithal.carrel.data.SavedSession
import uk.co.zenithal.carrel.data.sessionsDoneWith
import uk.co.zenithal.carrel.data.sessionsToSend

class SessionClockTest {
    private val start = 1_800_000_000_000L
    private fun at(minutes: Double) = start + (minutes * 60_000).toLong()
    private fun at(minutes: Int) = at(minutes.toDouble())

    private fun clock(recent: SavedSession? = null) = SessionClock("reader", 1, recent)
    /** A book opened at 10% at minute 0. */
    private fun opened() = clock().apply {
        resume(at(0))
        arrived(0.1, false, at(0))
    }
    private val SessionClock.minutes get() = session!!.readMs / 60_000.0

    @Test
    fun countsTheTimeBetweenPageTurns() {
        val clock = opened()
        clock.arrived(0.11, true, at(2))
        clock.arrived(0.12, true, at(5))
        clock.pause(at(6))
        assertEquals(6.0, clock.minutes, 0.0)
        assertEquals(at(0), clock.session!!.startedAt)
        assertEquals(at(6), clock.session!!.lastReadAt)
        assertEquals(0.1, clock.session!!.startProgression, 0.0)
        assertEquals(0.12, clock.session!!.endProgression, 0.0)
    }

    @Test
    fun stopsTenMinutesAfterAPageTurn() {
        val clock = opened()
        clock.count(at(5))
        clock.count(at(12))
        clock.count(at(13))
        assertEquals(10.0, clock.minutes, 0.0)
        // The next page turn starts it again, in the same session: it stopped 14 minutes ago.
        val id = clock.session!!.id
        clock.arrived(0.11, true, at(24))
        clock.pause(at(25))
        assertEquals(11.0, clock.minutes, 0.0)
        assertEquals(id, clock.session!!.id)
    }

    @Test
    fun doesNotCountTimeOffScreen() {
        val clock = opened()
        clock.pause(at(3))
        clock.arrived(0.5, false, at(4))
        clock.count(at(8))
        clock.resume(at(10))
        clock.pause(at(12))
        assertEquals(5.0, clock.minutes, 0.0)
        assertEquals(0.1, clock.session!!.endProgression, 0.0)
    }

    @Test
    fun startsAnotherAfterALongBreak() {
        val clock = opened()
        clock.arrived(0.2, true, at(1))
        clock.pause(at(3))
        val first = clock.session!!
        clock.resume(at(18))
        assertEquals(first.id, clock.session!!.id)
        clock.pause(at(18))
        clock.resume(at(18.1))
        assertNotEquals(first.id, clock.session!!.id)
        assertEquals(0.2, clock.session!!.startProgression, 0.0)
        assertEquals(0L, clock.session!!.readMs)
        assertEquals(3 * 60_000L, first.readMs)
    }

    @Test
    fun carriesOnFromBeforeTheAppClosed() {
        val before = opened().apply { arrived(0.2, true, at(4)) }.session!!
        val clock = clock(before)
        clock.resume(at(10))
        clock.arrived(0.2, false, at(10))
        clock.arrived(0.21, true, at(11))
        assertEquals(before.id, clock.session!!.id)
        assertEquals(5.0, clock.minutes, 0.0)
        assertEquals(0.1, clock.session!!.startProgression, 0.0)
    }

    @Test
    fun startsFromWhereTheReaderSettles() {
        val clock = opened()
        // Going to the place another device saved isn't reading up to it.
        clock.arrived(0.6, false, at(0.1))
        clock.arrived(0.61, true, at(1))
        assertEquals(0.6, clock.session!!.startProgression, 0.0)
        // Nor does a jump later move the start.
        clock.arrived(0.3, false, at(2))
        assertEquals(0.6, clock.session!!.startProgression, 0.0)
        assertEquals(0.3, clock.session!!.endProgression, 0.0)
    }

    @Test
    fun carriesOnWhenTheClockIsPutBack() {
        val clock = opened()
        clock.count(at(2))
        clock.count(at(-60))
        clock.count(at(-59))
        assertEquals(3.0, clock.minutes, 0.0)
    }

    @Test
    fun startsNothingUntilAPageShows() {
        val clock = clock()
        clock.resume(at(0))
        clock.pause(at(5))
        assertNull(clock.session)
    }

    @Test
    fun sendsOnlySessionsOfAMinuteOrMore() {
        fun session(id: String, readMs: Long, sentMs: Long = 0) = SavedSession(id, "reader", 1, at(0), "2027-01-15", at(5), readMs, 0.1, 0.2, sentMs)
        val short = session("short", 59_999)
        val waiting = session("waiting", 60_000)
        val more = session("more", 90_000, 60_000)
        val sent = session("sent", 90_000, 90_000)
        val all = listOf(short, waiting, more, sent)
        assertEquals(listOf(waiting, more), sessionsToSend(all))
        assertEquals(emptyList<SavedSession>(), sessionsDoneWith(all, at(20)))
        assertEquals(listOf(short, sent), sessionsDoneWith(all, at(21)))
    }
}
