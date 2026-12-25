package uk.co.zenithal.carrel.data

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class ReadingTimeTest {
    private fun days(vararg dates: String) = dates.map { ReadingDay(it, 600) }

    /** A Friday. */
    private val today = LocalDate.of(2026, 12, 25)

    @Test
    fun `nothing read`() = assertEquals(ReadingTime(0, 0, 0), readingTime(emptyList(), today))

    @Test
    fun `the week starts on Monday`() {
        val days = days("2026-12-20", "2026-12-21", "2026-12-25")
        assertEquals(1200, readingTime(days, today).secondsThisWeek)
        // On the Monday itself, and the Sunday before.
        assertEquals(600, readingTime(days("2026-12-20", "2026-12-21"), LocalDate.of(2026, 12, 21)).secondsThisWeek)
        assertEquals(1200, readingTime(days("2026-12-14", "2026-12-20"), LocalDate.of(2026, 12, 20)).secondsThisWeek)
    }

    @Test
    fun `a streak runs up to today`() = assertEquals(3, readingTime(days("2026-12-21", "2026-12-23", "2026-12-24", "2026-12-25"), today).streak)

    @Test
    fun `a day not read yet doesn't break the streak, but a day missed does`() {
        assertEquals(2, readingTime(days("2026-12-23", "2026-12-24"), today).streak)
        assertEquals(0, readingTime(days("2026-12-22", "2026-12-23"), today).streak)
    }

    @Test
    fun `the longest streak outlasts being broken, and crosses months and years`() {
        val time = readingTime(days("2025-12-30", "2025-12-31", "2026-01-01", "2026-12-25"), today)
        assertEquals(3, time.longestStreak)
        assertEquals(1, time.streak)
    }

    @Test
    fun `time rounds to the minute, and up to the hour`() {
        assertEquals("1 m", formatReadingTime(60))
        assertEquals("1 h 0 m", formatReadingTime(3599))
        assertEquals("2 h 5 m", formatReadingTime(7510))
    }
}
