package uk.co.zenithal.carrel.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import uk.co.zenithal.carrel.LocalContainer
import uk.co.zenithal.carrel.auth.Session
import uk.co.zenithal.carrel.data.FeedItem
import uk.co.zenithal.carrel.data.OWN_FOLLOWS_PATH
import uk.co.zenithal.carrel.data.OwnFollows
import uk.co.zenithal.carrel.data.formatLongDate
import uk.co.zenithal.carrel.data.listNames
import uk.co.zenithal.carrel.ui.auth.Muted
import uk.co.zenithal.carrel.ui.components.Cover
import uk.co.zenithal.carrel.ui.components.ErrorNotice
import uk.co.zenithal.carrel.ui.components.LinkButton
import uk.co.zenithal.carrel.ui.components.PrimaryButton
import uk.co.zenithal.carrel.ui.components.SkeletonLine
import uk.co.zenithal.carrel.ui.library.StarDisplay
import uk.co.zenithal.carrel.ui.library.underRule
import uk.co.zenithal.carrel.ui.rememberLoaded
import uk.co.zenithal.carrel.ui.theme.Carrel
import uk.co.zenithal.carrel.ui.you.Avatar
import uk.co.zenithal.carrel.ui.you.ReviewBody
import uk.co.zenithal.carrel.ui.you.reportReview

/** What the readers the signed-in reader follows have been reading, latest first, as the website's Following tab. */
@Composable
internal fun Following(openBook: (path: String) -> Unit, openReader: (String) -> Unit) {
    val container = LocalContainer.current
    val session by container.session.state.collectAsStateWithLifecycle()
    // One per reader, so signing in as someone else doesn't show the last reader's feed.
    val model = viewModel(key = (session as? Session.SignedIn)?.userId) { FeedViewModel(container.api) }
    val follows = rememberLoaded(OWN_FOLLOWS_PATH, OwnFollows.serializer()).loaded.data
    // Coming back to the app counts as showing it, too.
    LifecycleStartEffect(model) {
        model.refresh()
        onStopOrDispose {}
    }

    val items = model.items
    Column(Modifier.padding(top = 28.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
        when {
            items == null && model.error == null -> Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                SkeletonLine(1f)
                SkeletonLine(0.6f)
                SkeletonLine(1f)
            }
            items?.isEmpty() == true && model.next == null && model.error == null -> Muted(
                if (follows?.followingCount == 0) {
                    "Follow other readers to see what they’re reading here. Find them by username in Search."
                } else {
                    "Nothing yet. When the readers you follow start, finish, or review a book, it’ll show up here."
                },
            )
            else -> items?.forEach { item -> key(item.id) { FeedCard(item, openBook, openReader) } }
        }
        model.error?.let { ErrorNotice(it, model::retry) }
        if (model.next != null && model.error == null) {
            PrimaryButton(if (model.loading) "Loading…" else "Load more", { model.loadMore() }, enabled = !model.loading)
        }
    }
}

@Composable
private fun FeedCard(item: FeedItem, openBook: (path: String) -> Unit, openReader: (String) -> Unit) {
    val colors = Carrel.colors
    val context = LocalContext.current
    val book = item.book
    val username = item.reader.username
    val open = { openBook("/books/${book.id}") }
    Row(Modifier.fillMaxWidth().underRule(colors.rule).padding(bottom = 24.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Cover(book.coverUrl, book.title, book.authors.firstOrNull(), 56.dp, Modifier.clickable(onClickLabel = "Open", role = Role.Button, onClick = open))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                Modifier.clickable(onClickLabel = "Open profile", role = Role.Button) { openReader(username) }.padding(bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Avatar(item.reader.avatarUrl, "@$username’s profile picture", diameter = 24.dp, zoomable = false)
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(color = colors.ink)) { append("@$username") }
                        append(" ${item.kind.did}")
                    },
                    style = Carrel.type.mono,
                    color = colors.inkSoft,
                )
            }
            Text(book.title, style = Carrel.type.heading, color = colors.ink, modifier = Modifier.clickable(onClickLabel = "Open", role = Role.Button, onClick = open))
            if (book.authors.isNotEmpty()) Text(listNames(book.authors), style = Carrel.type.body, color = colors.inkSoft)
            item.rating?.let { StarDisplay(it, Modifier.padding(top = 4.dp)) }
            formatLongDate(item.occurredAt)?.let { Text(it, style = Carrel.type.mono, color = colors.inkSoft) }
            item.review?.let { review ->
                ReviewBody(review, hideSpoilers = true, short = true, modifier = Modifier.padding(top = 6.dp))
                LinkButton("Report", { reportReview(context, username, book) }, color = colors.inkFaint)
            }
        }
    }
}
