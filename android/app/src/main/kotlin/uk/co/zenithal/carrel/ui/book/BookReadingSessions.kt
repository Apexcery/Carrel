package uk.co.zenithal.carrel.ui.book

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import uk.co.zenithal.carrel.data.BookSessions
import uk.co.zenithal.carrel.data.LIBRARY_PATH
import uk.co.zenithal.carrel.data.LibrarySerializer
import uk.co.zenithal.carrel.data.bookSessionsPath
import uk.co.zenithal.carrel.data.formatCount
import uk.co.zenithal.carrel.data.formatDate
import uk.co.zenithal.carrel.data.formatReadingTime
import uk.co.zenithal.carrel.reader.readPercent
import uk.co.zenithal.carrel.ui.components.LinkButton
import uk.co.zenithal.carrel.ui.components.SectionTitle
import uk.co.zenithal.carrel.ui.components.Stat
import uk.co.zenithal.carrel.ui.rememberLoaded
import uk.co.zenithal.carrel.ui.theme.Carrel

/**
 * The signed-in reader's own time in a book, in the eReader, with the latest sessions on request, as on the website.
 * Hidden until there is some.
 */
@Composable
fun BookReadingSessions(bookId: Long) {
    // They go with the book when it's removed from the library, which shows there first.
    val library = rememberLoaded(LIBRARY_PATH, LibrarySerializer).loaded.data
    if (library?.any { it.book.id == bookId } != true) return
    val sessions = rememberLoaded(bookSessionsPath(bookId), BookSessions.serializer()).loaded.data
    if (sessions == null || sessions.count == 0) return
    val colors = Carrel.colors
    var open by rememberSaveable(bookId) { mutableStateOf(false) }

    Column(Modifier.padding(top = 30.dp, bottom = 6.dp)) {
        SectionTitle("Reading sessions")
        Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Stat("Time read", formatReadingTime(sessions.seconds), Modifier.weight(1f))
            Stat("Sessions", formatCount(sessions.count), Modifier.weight(1f))
        }
        LinkButton(
            if (open) "Hide latest sessions" else "Show latest sessions",
            { open = !open },
            Modifier.semantics { stateDescription = if (open) "Expanded" else "Collapsed" },
        )
        if (open) Spacer(Modifier.height(6.dp))
        if (open) sessions.latest.forEach { session ->
            val from = readPercent(session.startProgression)
            val to = readPercent(session.endProgression)
            HorizontalDivider(color = colors.rule)
            Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(formatDate(session.startedOn).orEmpty(), style = Carrel.type.mono, color = colors.inkSoft, modifier = Modifier.weight(1f))
                Text(formatReadingTime(session.seconds.toLong()), style = Carrel.type.mono, color = colors.inkSoft, modifier = Modifier.weight(1f))
                Text(
                    if (from == to) "$to%" else "$from% → $to%",
                    style = Carrel.type.mono,
                    color = colors.inkSoft,
                    modifier = Modifier.weight(1f).semantics { contentDescription = if (from == to) "$to%" else "$from% to $to%" },
                )
            }
        }
    }
}
