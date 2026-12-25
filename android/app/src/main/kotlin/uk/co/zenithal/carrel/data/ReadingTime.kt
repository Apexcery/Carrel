package uk.co.zenithal.carrel.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

// Time spent reading in the eReader. Ported from web/src/readingTime.ts; keep the two in step.

/** A sitting with a book; the date is where the reader was, and the progressions from 0 to 1. */
@Serializable
data class BookSession(val startedOn: String, val seconds: Int, val startProgression: Double, val endProgression: Double)

/** Time read in a book: all its sessions, and the latest few, newest first. */
@Serializable
data class BookSessions(val count: Int, val seconds: Long, val latest: List<BookSession>)

fun bookSessionsPath(bookId: Long) = "/library/books/$bookId/sessions"

/** A day with some reading in the eReader. */
@Serializable
data class ReadingDay(val date: String, val seconds: Long)

const val READING_DAYS_PATH = "/library/sessions/days"
val ReadingDaysSerializer = ListSerializer(ReadingDay.serializer())

/**
 * `secondsThisWeek` is since Monday. `streak` is days in a row with some reading, up to today, or yesterday when there's
 * been none yet today.
 */
data class ReadingTime(val secondsThisWeek: Long, val streak: Int, val longestStreak: Int)

/** This week's reading and the streaks, on `today`, from the days with any reading, oldest first. */
fun readingTime(days: List<ReadingDay>, today: LocalDate): ReadingTime {
    val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    var secondsThisWeek = 0L
    var run = 0
    var longest = 0
    var last: LocalDate? = null
    for ((date, seconds) in days) {
        val day = LocalDate.parse(date)
        if (day >= monday) secondsThisWeek += seconds
        run = if (last != null && day == last.plusDays(1)) run + 1 else 1
        longest = maxOf(longest, run)
        last = day
    }
    return ReadingTime(secondsThisWeek, if (last != null && last >= today.minusDays(1)) run else 0, longest)
}

/** To the nearest minute, which can round up to a whole hour. */
fun formatReadingTime(seconds: Long): String = formatDuration(Math.round(seconds / 60.0).toInt() * 60)
