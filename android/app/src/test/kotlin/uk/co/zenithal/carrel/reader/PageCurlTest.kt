package uk.co.zenithal.carrel.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class PageCurlTest {
    /** Two pages side by side, 1000 by 600, the spine down the middle: the right page turns. */
    private val spread = CurlLayout(width = 1000f, height = 600f, left = 500f, right = 1000f, top = 0f, bottom = 600f)

    private fun curled(curl: Curl?): Curl = curl ?: throw AssertionError("the page lies flat")

    private fun near(expected: Pt, actual: Pt) {
        assertEquals(expected.x, actual.x, 0.5f)
        assertEquals(expected.y, actual.y, 0.5f)
    }

    @Test
    fun liesFlatBeforeItsLifted() {
        assertNull(curlAt(spread, grab = 300f, progress = 0f))
        assertNull(curlBetween(spread, Pt(800f, 300f), Pt(800f, 300f)))
    }

    @Test
    fun landsOnThePageBesideItTurnedOver() {
        val curl = curled(curlAt(spread, grab = 300f, progress = 1f))
        // The whole page is lifted, and its back lies exactly over the left page.
        assertEquals(500f, curl.lifted.minOf { it.x }, 0.5f)
        assertEquals(1000f, curl.lifted.maxOf { it.x }, 0.5f)
        assertEquals(0f, curl.back.minOf { it.x }, 0.5f)
        assertEquals(500f, curl.back.maxOf { it.x }, 0.5f)
    }

    @Test
    fun followsAFingerHoldingThePage() {
        // The point held goes to where the finger is: it's folded over by the fold.
        val from = Pt(900f, 300f)
        val to = Pt(700f, 250f)
        val curl = curled(curlBetween(spread, from, to))
        val d = (from.x - curl.fold.x) * curl.normal.x + (from.y - curl.fold.y) * curl.normal.y
        near(to, Pt(from.x - 2 * d * curl.normal.x, from.y - 2 * d * curl.normal.y))
    }

    @Test
    fun keepsTheSpineFlat() {
        // However far the finger goes, the page doesn't fold across the spine: nothing of it lifts there.
        val from = Pt(950f, 100f)
        for (to in listOf(Pt(-500f, 100f), Pt(200f, 900f), Pt(450f, -300f), Pt(500f, 600f))) {
            val curl = curlBetween(spread, from, to) ?: continue
            val beyond = { p: Pt -> (p.x - curl.fold.x) * curl.normal.x + (p.y - curl.fold.y) * curl.normal.y }
            assertTrue("spine lifted with the finger at $to", beyond(Pt(500f, 0f)) <= 0.5f && beyond(Pt(500f, 600f)) <= 0.5f)
            // Paper doesn't stretch: the held point is no further from the spine's ends than it started.
            val at = reachable(spread, from, to)
            assertTrue(hypot(at.x - 500f, at.y - 0f) <= hypot(from.x - 500f, from.y - 0f) + 0.5f)
            assertTrue(hypot(at.x - 500f, at.y - 600f) <= hypot(from.x - 500f, from.y - 600f) + 0.5f)
        }
    }

    @Test
    fun liftsAtTheCornerItsTurnedFrom() {
        // Lifted near the top, the fold slants, and the top corner lifts first.
        val curl = curled(curlAt(spread, grab = 0f, progress = 0.2f))
        assertTrue(curl.lifted.any { it.x == 1000f && it.y == 0f })
        assertTrue(curl.lifted.none { it.x == 1000f && it.y == 600f })
    }

    @Test
    fun slantsByWhereItStartedNotWhereTheFingerGoes() {
        // From the middle it goes straight across; from near the top, it comes down towards the middle as it goes, so
        // the top corner leads; either way it's back level as it lands.
        assertEquals(300f, liftedTo(spread, Pt(900f, 300f), 600f).y, 0.01f)
        val fromTop = Pt(900f, 50f)
        assertTrue(liftedTo(spread, fromTop, 600f).y > 50f)
        assertEquals(50f, liftedTo(spread, fromTop, spread.landed(fromTop).x).y, 0.5f)
        val curl = curled(curlBetween(spread, fromTop, liftedTo(spread, fromTop, 700f)))
        assertTrue(curl.lifted.any { it.x == 1000f && it.y == 0f })
    }

    @Test
    fun mirrorsForABookReadRightToLeft() {
        val curl = curled(curlAt(spread, grab = 300f, progress = 0.5f)).mirror(1000f)
        assertTrue(curl.lifted.all { it.x <= 500.5f })
        assertTrue(curl.normal.x < 0)
    }
}
