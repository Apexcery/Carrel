package uk.co.zenithal.carrel.ui.you

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import uk.co.zenithal.carrel.LocalContainer
import uk.co.zenithal.carrel.data.FinishedRead
import uk.co.zenithal.carrel.data.LIBRARY_PATH
import uk.co.zenithal.carrel.data.LibraryItem
import uk.co.zenithal.carrel.data.LibrarySerializer
import uk.co.zenithal.carrel.data.Profile
import uk.co.zenithal.carrel.data.Reader
import uk.co.zenithal.carrel.data.ReadingGoal
import uk.co.zenithal.carrel.data.formatCount
import uk.co.zenithal.carrel.data.formatDate
import uk.co.zenithal.carrel.data.goalPace
import uk.co.zenithal.carrel.data.reviewYear
import uk.co.zenithal.carrel.data.yearHighlights
import uk.co.zenithal.carrel.data.yearInBooks
import uk.co.zenithal.carrel.ui.components.Cover
import uk.co.zenithal.carrel.ui.components.ErrorNotice
import uk.co.zenithal.carrel.ui.components.Kicker
import uk.co.zenithal.carrel.ui.components.LinkButton
import uk.co.zenithal.carrel.ui.components.SectionTitle
import uk.co.zenithal.carrel.ui.components.SkeletonLine
import uk.co.zenithal.carrel.ui.components.shelfEdge
import uk.co.zenithal.carrel.ui.library.StarDisplay
import uk.co.zenithal.carrel.ui.rememberLoaded
import uk.co.zenithal.carrel.ui.theme.Carrel
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.Month
import java.time.format.TextStyle
import java.util.Locale

/**
 * Points the signed-in reader to their Year in Review while it's open, on Home and the You tab, as the website's
 * banner. Dismissing it hides it on this device until next year's.
 */
@Composable
fun YearReviewBanner(open: () -> Unit, modifier: Modifier = Modifier) {
    val dismissals = LocalContainer.current.yearReview
    val year = remember { reviewYear(LocalDate.now()) } ?: return
    var dismissed by remember(year) { mutableStateOf(dismissals.dismissed(year)) }
    if (dismissed) return
    val colors = Carrel.colors
    Row(
        modifier
            .fillMaxWidth()
            .background(colors.paperRaised)
            .drawBehind { drawRect(colors.accent, size = Size(3.dp.toPx(), size.height)) }
            .padding(start = 20.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            "Your $year in books is ready",
            style = Carrel.type.body,
            color = colors.accent,
            modifier = Modifier.weight(1f).clickable(role = Role.Button, onClick = open).padding(vertical = 6.dp),
        )
        LinkButton("Dismiss", {
            dismissals.dismiss(year)
            dismissed = true
        })
    }
}

/**
 * A reader's Year in Review (the website's /@username/year): a look back at the books they finished, open from
 * 25 December to 7 January (see reviewYear), and at other times only saying when it comes back. `profile` is the
 * signed-in reader's: their own year comes from their library, as the You tab's does, and anyone else's from their
 * profile, which only shows when it's public.
 */
@Composable
fun YearReviewScreen(username: String, profile: Profile?, openBook: (path: String) -> Unit) {
    val own = profile != null && profile.username.equals(username, ignoreCase = true)
    val library = rememberLoaded(if (own) LIBRARY_PATH else null, LibrarySerializer)
    val reader = rememberLoaded(if (own) null else "/readers/$username", Reader.serializer())
    val year = remember { reviewYear(LocalDate.now()) }
    val colors = Carrel.colors
    Column(Modifier.fillMaxSize().background(colors.paper).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 24.dp)) {
        val error = if (own) library.loaded.error else reader.loaded.error
        val items = if (own) library.loaded.data else reader.loaded.data?.library
        when {
            year == null -> {
                Kicker("Year in Review")
                Text("Year in Review comes back on 25 December.", style = Carrel.type.body, color = colors.inkSoft, modifier = Modifier.padding(top = 8.dp))
            }
            // First, since a saved copy stays after the profile goes private, as on the profile.
            error?.status == 404 || (!own && reader.loaded.data?.restricted == true) -> NotFound()
            items != null -> {
                val goals = if (own) profile.goals else reader.loaded.data?.goals.orEmpty()
                YearReview(items, goals, year, if (own) null else reader.loaded.data?.username ?: username, openBook)
            }
            error != null -> ErrorNotice(error.message.orEmpty(), if (own) library.retry else reader.retry)
            else -> Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                SkeletonLine(0.5f, 36.dp)
                SkeletonLine(1f)
                SkeletonLine(0.6f)
            }
        }
    }
}

/** The page itself, as the website's; `owner` is another reader's username. */
@Composable
private fun YearReview(items: List<LibraryItem>, goals: List<ReadingGoal>, year: Int, owner: String?, openBook: (String) -> Unit) {
    val colors = Carrel.colors
    val highlights = remember(items, year) { yearHighlights(items, year) }
    val now = remember(items, year) { yearInBooks(items, year) }
    val before = remember(items, year) { yearInBooks(items, year - 1) }

    Text(if (owner == null) "Your $year in books" else "@$owner’s $year in books", style = Carrel.type.displayMedium, color = colors.ink)
    if (highlights == null) {
        Text("No books finished in $year.", style = Carrel.type.body, color = colors.inkSoft, modifier = Modifier.padding(top = 18.dp))
        return
    }
    Column(Modifier.padding(top = 18.dp)) { YearFigures(items, year) }

    goals.firstOrNull { it.year == year }?.let { goal ->
        Section("Reading goal") {
            Text(
                buildAnnotatedString {
                    withStyle(Carrel.type.heading.toSpanStyle().copy(color = colors.ink)) { append(formatCount(now.finished)) }
                    append(" of ${formatCount(goal.books)} ${if (goal.books == 1) "book" else "books"}")
                },
                style = Carrel.type.body,
                color = colors.inkSoft,
            )
            // While the year is still running, how it's going, as on the profile.
            val today = LocalDateTime.now()
            Text(
                when {
                    today.year == year -> goalPace(now.finished, goal.books, today)
                    now.finished >= goal.books -> "Goal met"
                    else -> "Goal missed"
                },
                style = Carrel.type.mono,
                color = colors.ink,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }

    if (highlights.topRated.isNotEmpty()) {
        Section("Top rated") {
            LazyRow(Modifier.fillMaxWidth().shelfEdge(colors.ruleStrong), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                items(highlights.topRated, key = { it.item.book.id }) { read ->
                    val book = read.item.book
                    Column(
                        Modifier
                            .width(92.dp)
                            .clickable(onClickLabel = "Open", role = Role.Button) { openBook("/books/${book.id}") }
                            .semantics(mergeDescendants = true) { contentDescription = book.title },
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Cover(book.coverUrl, book.title, book.authors.firstOrNull(), 92.dp)
                        read.item.entry.rating?.let { StarDisplay(it) }
                    }
                }
            }
        }
    }

    Section("Highlights") {
        Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
            highlights.longest?.let { Highlight("Longest", it, pageCount(it), openBook) }
            highlights.shortest?.let { Highlight("Shortest", it, pageCount(it), openBook) }
            Highlight("First finished", highlights.first, formatDate(highlights.first.finishedOn), openBook)
            highlights.last?.let { Highlight("Last finished", it, formatDate(it.finishedOn), openBook) }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Busiest month", style = Carrel.type.mono, color = colors.inkSoft)
                Text(Month.of(highlights.busiestMonth).getDisplayName(TextStyle.FULL, Locale.UK), style = Carrel.type.body, color = colors.ink)
                Text(count(highlights.busiestMonthBooks, "book"), style = Carrel.type.mono, color = colors.inkSoft)
            }
        }
    }

    // Left out when there's nothing to compare with.
    if (before.finished > 0) {
        Section("Compared with ${year - 1}") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Comparison(now.finished, before.finished, "book", year - 1)
                Comparison(now.pages, before.pages, "page", year - 1)
            }
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(Modifier.padding(top = 44.dp)) {
        SectionTitle(title)
        Column(Modifier.padding(top = 14.dp)) { content() }
    }
}

/** A book that stands out, with its cover, opening it when tapped. */
@Composable
private fun Highlight(label: String, read: FinishedRead, detail: String?, openBook: (String) -> Unit) {
    val colors = Carrel.colors
    val book = read.item.book
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = Carrel.type.mono, color = colors.inkSoft)
        Row(
            Modifier.fillMaxWidth().clickable(onClickLabel = "Open", role = Role.Button) { openBook("/books/${book.id}") },
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Cover(book.coverUrl, book.title, book.authors.firstOrNull(), 64.dp)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(book.title, style = Carrel.type.body, color = colors.ink)
                detail?.let { Text(it, style = Carrel.type.mono, color = colors.inkSoft) }
            }
        }
    }
}

/** E.g. "24 books, up from 18 in 2025". */
@Composable
private fun Comparison(now: Int, then: Int, unit: String, year: Int) {
    val colors = Carrel.colors
    Text(
        buildAnnotatedString {
            withStyle(Carrel.type.heading.toSpanStyle().copy(color = colors.ink)) { append(formatCount(now)) }
            append(" ${if (now == 1) unit else "${unit}s"}, ")
            append(if (now == then) "the same as in $year" else "${if (now > then) "up" else "down"} from ${count(then, unit)} in $year")
        },
        style = Carrel.type.body,
        color = colors.inkSoft,
    )
}

private fun pageCount(read: FinishedRead): String = count(read.item.book.pageCount!!, "page")

private fun count(n: Int, unit: String) = "${formatCount(n)} ${if (n == 1) unit else "${unit}s"}"
