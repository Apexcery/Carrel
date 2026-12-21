package uk.co.zenithal.carrel.data

import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.math.abs
import kotlin.math.roundToInt

// Ported from web/src/shelves.ts, web/src/components/ReadingGoal.tsx, web/src/components/YearInBooks.tsx, and
// web/src/yearReview.ts; keep them in step.

/** The most a reading goal can be; the API allows the same. */
const val MAX_GOAL_BOOKS = 1000

/** A read finished in a year: the book, and the date it was finished. */
data class FinishedRead(val item: LibraryItem, val finishedOn: String)

/** Reads finished in a year, one for each read, so a book read twice that year counts twice. */
fun readsFinishedIn(items: List<LibraryItem>, year: Int): List<FinishedRead> =
    items.flatMap { item ->
        item.entry.reads.mapNotNull { read -> read.finishedOn?.takeIf { it.startsWith("$year-") }?.let { FinishedRead(item, it) } }
    }

/**
 * Against where the reader would be by now, to the nearest book, reading at an even rate to reach the goal. On the
 * profile's goal, and in Year in Review until 1 January.
 */
fun goalPace(finished: Int, books: Int, now: LocalDateTime): String {
    if (finished >= books) return "Goal reached"
    val start = LocalDateTime.of(now.year, 1, 1, 0, 0)
    val share = Duration.between(start, now).toMillis().toDouble() / Duration.between(start, start.plusYears(1)).toMillis()
    val difference = finished - (books * share).roundToInt()
    val count = "${abs(difference)} ${if (abs(difference) == 1) "book" else "books"}"
    return when {
        difference > 0 -> "$count ahead of schedule"
        difference < 0 -> "$count behind schedule"
        else -> "On track"
    }
}

/**
 * A reader's year so far: books finished (rereads count again), pages read (from each book's edition, so books without
 * a page count add none), the average rating of the books finished (null until one has a rating), and the titles
 * finished in each month, January first.
 */
data class YearInBooks(val finished: Int, val pages: Int, val averageRating: Double?, val months: List<List<String>>)

fun yearInBooks(items: List<LibraryItem>, year: Int): YearInBooks {
    val reads = readsFinishedIn(items, year)
    val ratings = reads.map { it.item }.distinct().mapNotNull { it.entry.rating }
    return YearInBooks(
        finished = reads.size,
        pages = reads.sumOf { it.item.book.pageCount ?: 0 },
        averageRating = ratings.takeIf { it.isNotEmpty() }?.average(),
        months = (1..12).map { month -> reads.filter { it.finishedOn.substring(5, 7).toInt() == month }.map { it.item.book.title } },
    )
}

/** Books listed under Top rated in Year in Review. */
private const val TOP_RATED = 5

/**
 * The year Year in Review looks back on, by the device's date, or null while it's closed. It opens from 25 December to
 * 7 January: up to 31 December it shows the year that's ending, and from 1 January the year just gone.
 */
fun reviewYear(today: LocalDate): Int? = when {
    today.monthValue == 12 && today.dayOfMonth >= 25 -> today.year
    today.monthValue == 1 && today.dayOfMonth <= 7 -> today.year - 1
    else -> null
}

/**
 * The parts of a reader's year that the profile's panel doesn't show, each book with the date its latest read that
 * year was finished. Rereads count again in the busiest month, but each book appears once among the top rated (the
 * highest rated, ties going to the book finished later), longest, and shortest. Books without a page count are left out
 * of longest and shortest, and shortest is null when it would be the same book as longest, as last is when it would
 * be the same read as first. The busiest month is 1 for January; ties go to the earlier month.
 */
data class YearHighlights(
    val topRated: List<FinishedRead>,
    val longest: FinishedRead?,
    val shortest: FinishedRead?,
    val first: FinishedRead,
    val last: FinishedRead?,
    val busiestMonth: Int,
    val busiestMonthBooks: Int,
)

/** Null for a year with no books finished. */
fun yearHighlights(items: List<LibraryItem>, year: Int): YearHighlights? {
    val reads = readsFinishedIn(items, year).sortedBy { it.finishedOn }
    if (reads.isEmpty()) return null
    // Each book once, with its latest finish that year (reads are oldest first, so later ones replace earlier ones).
    val books = reads.associateBy { it.item.book.id }.values.toList()
    val byPages = books.filter { it.item.book.pageCount != null }.sortedByDescending { it.item.book.pageCount }
    val longest = byPages.firstOrNull()
    val perMonth = (1..12).map { month -> reads.count { it.finishedOn.substring(5, 7).toInt() == month } }
    val busiest = perMonth.indexOf(perMonth.max())
    return YearHighlights(
        topRated = books.filter { it.item.entry.rating != null }
            .sortedWith(compareByDescending<FinishedRead> { it.item.entry.rating }.thenByDescending { it.finishedOn })
            .take(TOP_RATED),
        longest = longest,
        shortest = byPages.lastOrNull()?.takeIf { it !== longest },
        first = reads.first(),
        last = reads.last().takeIf { reads.size > 1 },
        busiestMonth = busiest + 1,
        busiestMonthBooks = perMonth[busiest],
    )
}
