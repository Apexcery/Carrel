package uk.co.zenithal.carrel.reader

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.publication.Publication
import org.readium.r2.shared.publication.services.locateProgression
import uk.co.zenithal.carrel.data.SavedBookmark
import uk.co.zenithal.carrel.data.formatLongDate
import uk.co.zenithal.carrel.ui.components.LinkButton
import uk.co.zenithal.carrel.ui.theme.Carrel

/** The bookmark's place, or null if it can't be read. */
internal val SavedBookmark.place get() = locatorFrom(locator)

private fun locatorFrom(json: String) = runCatching { Locator.fromJSON(JSONObject(json)) }.getOrNull()

/** A place saved from any copy of the book: exactly there, or in a copy without that part, as far through. */
internal suspend fun Publication.locate(locator: String, progression: Double): Locator? =
    locatorFrom(locator)?.takeIf { linkWithHref(it.href) != null } ?: locateProgression(progression)

/** The book's bookmarks, in book order: each one's chapter, how far through the book it is, its first words, and its date. */
@Composable
internal fun BookmarkList(bookmarks: List<SavedBookmark>, onOpen: (SavedBookmark) -> Unit, onRemove: (SavedBookmark) -> Unit) {
    val colors = Carrel.colors
    if (bookmarks.isEmpty()) {
        Text(
            "No bookmarks yet. The ribbon button at the top marks the page you’re on.",
            style = Carrel.type.body,
            color = colors.inkSoft,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 32.dp),
        )
        return
    }
    LazyColumn(
        Modifier
            .heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.6f).dp)
            .nestedScroll(KeepUpwardScroll)
            .padding(bottom = 24.dp),
    ) {
        itemsIndexed(bookmarks, key = { _, bookmark -> bookmark.id }) { index, bookmark ->
            val place = bookmark.place
            val words = bookmarkWords(place?.text?.highlight, place?.text?.after)
            val percent = "${readPercent(bookmark.progression)}%"
            Column {
                if (index > 0) HorizontalDivider(color = colors.rule)
                Row(Modifier.fillMaxWidth().padding(end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(
                        Modifier
                            .weight(1f)
                            .clickable(role = Role.Button) { onOpen(bookmark) }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        // Before the first chapter (a cover, say), or in a book without a contents list, there's no title.
                        Text(place?.title ?: "Bookmark", style = Carrel.type.body, color = colors.ink)
                        words?.let { Text(it, style = Carrel.type.body.copy(fontStyle = FontStyle.Italic), color = colors.inkSoft) }
                        Text(listOfNotNull(percent, formatLongDate(bookmark.createdAt)).joinToString(" · "), style = Carrel.type.mono, color = colors.inkSoft)
                    }
                    LinkButton("Remove", { onRemove(bookmark) }, Modifier.semantics { contentDescription = "Remove the bookmark at $percent" })
                }
            }
        }
    }
}

/** The bookmark button's ribbon, filled in on a marked page. */
@Composable
internal fun BookmarkIcon(marked: Boolean) {
    val color = if (marked) Carrel.colors.accent else Carrel.colors.ink
    Canvas(Modifier.size(width = 14.dp, height = 20.dp).semantics { contentDescription = "Bookmark this page" }) {
        val line = 1.5.dp.toPx()
        val path = ribbon(Size(size.width - line, size.height - line)).apply { translate(Offset(line / 2, line / 2)) }
        if (marked) drawPath(path, color, style = Fill)
        drawPath(path, color, style = Stroke(line, join = StrokeJoin.Round))
    }
}

/** On a marked page: a ribbon hanging from the top of its right margin. It takes no touches, which are the book's. */
@Composable
internal fun Ribbon(modifier: Modifier) {
    val color = Carrel.colors.accent
    Canvas(modifier.size(width = 10.dp,height = 30.dp).semantics { contentDescription = "Bookmarked" }) { drawPath(ribbon(size), color) }
}

private fun ribbon(size: Size) = Path().apply {
    lineTo(size.width, 0f)
    lineTo(size.width, size.height)
    lineTo(size.width / 2, size.height * 0.78f)
    lineTo(0f, size.height)
    close()
}
