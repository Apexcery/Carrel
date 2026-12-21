package uk.co.zenithal.carrel.ui.you

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import uk.co.zenithal.carrel.BuildConfig
import uk.co.zenithal.carrel.data.LIBRARY_PATH
import uk.co.zenithal.carrel.data.LibraryBook
import uk.co.zenithal.carrel.data.LibraryItem
import uk.co.zenithal.carrel.data.LibrarySerializer
import uk.co.zenithal.carrel.data.Profile
import uk.co.zenithal.carrel.data.Reader
import uk.co.zenithal.carrel.data.Review
import uk.co.zenithal.carrel.data.listNames
import uk.co.zenithal.carrel.data.reviewDates
import uk.co.zenithal.carrel.data.reviewedItems
import uk.co.zenithal.carrel.ui.CONTACT_EMAIL
import uk.co.zenithal.carrel.ui.components.Cover
import uk.co.zenithal.carrel.ui.components.ErrorNotice
import uk.co.zenithal.carrel.ui.components.Kicker
import uk.co.zenithal.carrel.ui.components.LinkButton
import uk.co.zenithal.carrel.ui.components.SectionTitle
import uk.co.zenithal.carrel.ui.components.SkeletonLine
import uk.co.zenithal.carrel.ui.library.ShelfHeading
import uk.co.zenithal.carrel.ui.library.StarDisplay
import uk.co.zenithal.carrel.ui.library.underRule
import uk.co.zenithal.carrel.ui.rememberLoaded
import uk.co.zenithal.carrel.ui.theme.Carrel

/** Newest reviews on a profile; the heading opens the rest. */
private const val PROFILE_REVIEWS = 3

/** Longer reviews are cut here on a profile and in the feed, with "Read more" for the rest. */
private const val SHORT_REVIEW = 600

/**
 * A reader's newest reviews on their profile, as the website's Reviews section. `owner` is another reader's username:
 * they only send public reviews, and the section only shows when there are some. Without `owner`, they're the signed-in
 * reader's own, private ones included.
 */
@Composable
internal fun ProfileReviews(items: List<LibraryItem>, owner: String?, openBook: (String) -> Unit, openAll: () -> Unit) {
    val reviews = reviewedItems(items)
    if (reviews.isEmpty() && owner != null) return
    Column(Modifier.padding(top = 40.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        if (reviews.isEmpty()) {
            SectionTitle("Reviews")
            Text("No reviews yet. Write one on a book’s page, under your rating.", style = Carrel.type.body, color = Carrel.colors.inkSoft)
        } else {
            ShelfHeading("Reviews", reviews.size, openAll)
            reviews.take(PROFILE_REVIEWS).forEach { (item, review) -> ReviewCard(item, review, owner, openBook, short = true) }
        }
    }
}

/**
 * Every review a reader has written, newest first (the website's /@username/reviews). `profile` is the signed-in
 * reader's: their own reviews come from their library, private ones included, and anyone else's from their profile.
 */
@Composable
fun ReviewsScreen(username: String, profile: Profile?, openBook: (path: String) -> Unit) {
    val own = profile != null && profile.username.equals(username, ignoreCase = true)
    val library = rememberLoaded(if (own) LIBRARY_PATH else null, LibrarySerializer)
    val reader = rememberLoaded(if (own) null else "/readers/$username", Reader.serializer())
    val colors = Carrel.colors
    Column(Modifier.fillMaxSize().background(colors.paper).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 24.dp)) {
        val error = if (own) library.loaded.error else reader.loaded.error
        val items = if (own) library.loaded.data else reader.loaded.data?.library
        val owner = if (own) null else reader.loaded.data?.username ?: username
        when {
            // First, since a saved copy stays after the profile goes private, as on the profile.
            error?.status == 404 || (!own && reader.loaded.data?.restricted == true) -> NotFound()
            items != null -> {
                val reviews = reviewedItems(items)
                Kicker(if (owner == null) "Your reviews" else "@$owner")
                Text("Reviews", style = Carrel.type.displayMedium, color = colors.ink, modifier = Modifier.padding(top = 8.dp))
                Text(
                    "${reviews.size} ${if (reviews.size == 1) "review" else "reviews"}",
                    style = Carrel.type.mono,
                    color = colors.inkSoft,
                    modifier = Modifier.padding(top = 6.dp, bottom = 28.dp),
                )
                if (reviews.isEmpty()) {
                    Text(
                        if (owner == null) "No reviews yet. Write one on a book’s page, under your rating." else "@$owner hasn’t reviewed any books yet.",
                        style = Carrel.type.body,
                        color = colors.inkSoft,
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(28.dp)) {
                    reviews.forEach { (item, review) -> ReviewCard(item, review, owner, openBook) }
                }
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

/**
 * A review with its book. The reader sees which of theirs are private or hold spoilers; on another reader's (`owner`),
 * spoilers wait to be asked for, and the review can be reported.
 */
@Composable
private fun ReviewCard(item: LibraryItem, review: Review, owner: String?, openBook: (String) -> Unit, short: Boolean = false) {
    val colors = Carrel.colors
    val context = LocalContext.current
    val open = { openBook("/books/${item.book.id}") }
    Row(Modifier.fillMaxWidth().underRule(colors.rule).padding(bottom = 24.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Cover(item.book.coverUrl, item.book.title, item.book.authors.firstOrNull(), 56.dp, Modifier.clickable(onClickLabel = "Open", role = Role.Button, onClick = open))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(item.book.title, style = Carrel.type.heading, color = colors.ink, modifier = Modifier.clickable(onClickLabel = "Open", role = Role.Button, onClick = open))
            if (item.book.authors.isNotEmpty()) Text(listNames(item.book.authors), style = Carrel.type.body, color = colors.inkSoft)
            item.entry.rating?.let { StarDisplay(it, Modifier.padding(top = 4.dp)) }
            val notes = if (owner == null) listOfNotNull("Private".takeIf { review.isPrivate }, "Contains spoilers".takeIf { review.containsSpoilers }) else emptyList()
            Text((listOf(reviewDates(review)) + notes).joinToString(" · "), style = Carrel.type.mono, color = colors.inkSoft)
            ReviewBody(review, hideSpoilers = owner != null, short = short, modifier = Modifier.padding(top = 6.dp))
            if (owner != null) LinkButton("Report", { reportReview(context, owner, item.book) }, color = colors.inkFaint)
        }
    }
}

/**
 * The review's text, with its line breaks. With `hideSpoilers`, a review with spoilers shows only once asked to; `short`
 * cuts a long one, with "Read more" for the rest.
 */
@Composable
internal fun ReviewBody(review: Review, hideSpoilers: Boolean, short: Boolean = false, modifier: Modifier = Modifier) {
    val colors = Carrel.colors
    var revealed by rememberSaveable(review.text) { mutableStateOf(false) }
    var expanded by rememberSaveable(review.text) { mutableStateOf(false) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (hideSpoilers && review.containsSpoilers && !revealed) {
            Text("This review contains spoilers.", style = Carrel.type.body, color = colors.inkSoft)
            LinkButton("Show it", { revealed = true })
            return@Column
        }
        val cut = short && !expanded && review.text.length > SHORT_REVIEW
        // Cut at a space, so no word is split.
        val shown = if (cut) review.text.take(SHORT_REVIEW).substringBeforeLast(' ').trimEnd() + "…" else review.text
        Text(shown, style = Carrel.type.body, color = colors.ink)
        if (cut) LinkButton("Read more", { expanded = true })
    }
}

/** Emails Carrel about another reader's review, naming the reader and the book (whose page address has its id). */
internal fun reportReview(context: Context, username: String, book: LibraryBook) {
    val site = BuildConfig.WEBSITE_URL
    val email = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:"))
        .putExtra(Intent.EXTRA_EMAIL, arrayOf(CONTACT_EMAIL))
        .putExtra(Intent.EXTRA_SUBJECT, "Report a review by @$username")
        .putExtra(Intent.EXTRA_TEXT, "@$username’s review of ${book.title} ($site/books/${book.id}), on $site/@$username/reviews\n\nWhat’s wrong with it:\n")
    try {
        context.startActivity(email)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "No email app found. Write to $CONTACT_EMAIL.", Toast.LENGTH_LONG).show()
    }
}
