package uk.co.zenithal.carrel.ui.search

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.ListSerializer
import uk.co.zenithal.carrel.LocalContainer
import uk.co.zenithal.carrel.auth.Session
import uk.co.zenithal.carrel.data.ApiException
import uk.co.zenithal.carrel.data.AuthorSearchResult
import uk.co.zenithal.carrel.data.BookSearchResult
import uk.co.zenithal.carrel.data.DiscoverShelves
import uk.co.zenithal.carrel.data.GENRES_PATH
import uk.co.zenithal.carrel.data.GenreIndex
import uk.co.zenithal.carrel.data.GenreLink
import uk.co.zenithal.carrel.data.LIBRARY_PATH
import uk.co.zenithal.carrel.data.LibrarySerializer
import uk.co.zenithal.carrel.data.PickGroup
import uk.co.zenithal.carrel.data.ReaderSummary
import uk.co.zenithal.carrel.data.ReadingStatus
import uk.co.zenithal.carrel.data.TopGenrePicks
import uk.co.zenithal.carrel.data.displaySubtitle
import uk.co.zenithal.carrel.data.formatCount
import uk.co.zenithal.carrel.data.listNames
import uk.co.zenithal.carrel.data.randomPick
import uk.co.zenithal.carrel.data.seriesPosition
import uk.co.zenithal.carrel.ui.auth.Muted
import uk.co.zenithal.carrel.ui.components.Cover
import uk.co.zenithal.carrel.ui.components.ErrorNotice
import uk.co.zenithal.carrel.ui.components.FormMessage
import uk.co.zenithal.carrel.ui.components.Gap
import uk.co.zenithal.carrel.ui.components.GenreLinks
import uk.co.zenithal.carrel.ui.components.HardcoverRating
import uk.co.zenithal.carrel.ui.components.Kicker
import uk.co.zenithal.carrel.ui.components.LinkButton
import uk.co.zenithal.carrel.ui.components.SectionTitle
import uk.co.zenithal.carrel.ui.components.SkeletonLine
import uk.co.zenithal.carrel.ui.components.Tabs
import uk.co.zenithal.carrel.ui.components.Tone
import uk.co.zenithal.carrel.ui.rememberLoaded
import uk.co.zenithal.carrel.ui.rememberOwnedHardcoverIds
import uk.co.zenithal.carrel.ui.theme.Carrel
import uk.co.zenithal.carrel.ui.you.Avatar
import kotlin.random.Random

/**
 * The Search tab: a search box, then results as the website lists them. Before searching, the reader's recent
 * searches and the genres to browse. `searchFor` is a search to run from a link or a share, until `onSearchedFor`.
 * A scanned barcode's ISBN goes to `findIsbn`.
 */
@Composable
fun SearchScreen(
    openBook: (path: String) -> Unit,
    openSeries: (hardcoverId: Int, fromBook: Int?) -> Unit,
    openAuthor: (hardcoverId: Int) -> Unit,
    openReader: (username: String) -> Unit,
    openGenre: (GenreLink) -> Unit,
    openAllGenres: () -> Unit,
    findIsbn: (isbn: String) -> Unit,
    searchFor: String?,
    onSearchedFor: () -> Unit,
) {
    val container = LocalContainer.current
    val context = LocalContext.current
    val model = viewModel { SearchViewModel(container.api, container.recentSearches) }
    val session by container.session.state.collectAsStateWithLifecycle()
    val userId = (session as? Session.SignedIn)?.userId.orEmpty()
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var text by rememberSaveable { mutableStateOf(model.query.orEmpty()) }
    // Read again after each search or clear, so the list stays current.
    var recentVersion by remember { mutableStateOf(0) }
    val recent = remember(userId, recentVersion, model.query) { container.recentSearches.get(userId) }
    val list = rememberLazyListState()
    // The dice in the search box opens a random book, leaving out books the reader has. Signed in, from the popular ones
    // in the reader's top genres, a genre more likely the more of their books have it. Signed out, or without top genres
    // (which come from the books they've read or are reading), from the Discover shelves that are out already.
    val library = rememberLoaded(if (userId.isNotEmpty()) LIBRARY_PATH else null, LibrarySerializer).loaded.data
    val owned = rememberOwnedHardcoverIds()
    val hasTopGenres = library?.any { it.entry.status == ReadingStatus.Read || it.entry.status == ReadingStatus.Reading } == true
    val scope = rememberCoroutineScope()
    var topPicks by remember { mutableStateOf<List<TopGenrePicks>?>(null) }
    var discover by remember { mutableStateOf<DiscoverShelves?>(null) }
    var pickNote by remember { mutableStateOf<String?>(null) }

    fun pickRandomBook() {
        pickNote = null
        scope.launch {
            val groups = try {
                val top = if (hasTopGenres) {
                    topPicks ?: container.api.get("/library/genre-picks/top", ListSerializer(TopGenrePicks.serializer())).also { topPicks = it }
                } else {
                    null
                }
                // None when their books have only broad genres, or Hardcover can't be reached; then pick as if signed out.
                if (top != null && top.any { it.books.isNotEmpty() }) {
                    top.map { PickGroup(it.books, it.readerBooks) }
                } else {
                    val shelves = discover ?: container.api.get("/discover", DiscoverShelves.serializer()).also { discover = it }
                    listOf(PickGroup(shelves.popular + shelves.newReleases + shelves.topRated))
                }
            } catch (e: ApiException) {
                pickNote = e.message
                return@launch
            }
            val book = randomPick(groups, owned.orEmpty(), lastRandomPick, Random.nextDouble())
            if (book == null) {
                pickNote = "You have every book it could pick already."
            } else {
                lastRandomPick = book.hardcoverId
                openBook("/books/hardcover/${book.hardcoverId}")
            }
        }
    }

    fun search(q: String) {
        if (q.isBlank()) return
        text = q.trim()
        model.search(q, userId)
        keyboard?.hide()
        focus.clearFocus()
    }
    LaunchedEffect(model.scannedIsbn) {
        model.scannedIsbn?.let {
            findIsbn(it)
            model.onScanHandled()
        }
    }
    LaunchedEffect(searchFor) {
        searchFor?.let {
            search(it)
            onSearchedFor()
        }
    }

    // Load the next page as the reader nears the end of what's shown.
    val nearEnd by remember { derivedStateOf { (list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= list.layoutInfo.totalItemsCount - 4 } }
    LaunchedEffect(nearEnd, model.results.size, model.tab) {
        if (nearEnd && model.tab == SearchTab.Books && model.results.isNotEmpty() && model.error == null) model.loadMore()
    }

    LazyColumn(state = list, modifier = Modifier.fillMaxSize().background(Carrel.colors.paper), contentPadding = PaddingValues(16.dp, 20.dp)) {
        item {
            Column {
                SearchBox(
                    text = text,
                    onTextChange = {
                        text = it
                        if (it.isBlank()) model.clear()
                    },
                    onSearch = { search(text) },
                    onScan = { model.scan(context) },
                    onRandomBook = if (owned != null) ::pickRandomBook else null,
                )
                model.scanMessage?.let { FormMessage(it, Tone.Error, Modifier.padding(top = 10.dp)) }
                pickNote?.let { FormMessage(it, modifier = Modifier.padding(top = 10.dp)) }
            }
        }
        val query = model.query
        if (query == null) {
            item { Idle(recent, ::search, { container.recentSearches.clear(userId); recentVersion++ }, openGenre, openAllGenres) }
        } else {
            item {
                Column(Modifier.padding(top = 28.dp, bottom = 12.dp)) {
                    Kicker("Search")
                    Text("“$query”", style = Carrel.type.displayMedium, color = Carrel.colors.ink, modifier = Modifier.padding(top = 8.dp, bottom = 6.dp))
                    val tabs = SearchTab.entries.map { tab ->
                        val count = when (tab) {
                            SearchTab.Books -> model.found
                            SearchTab.Authors -> model.authors.found?.size
                            SearchTab.Readers -> model.readers.found?.size
                        }
                        tab to listOfNotNull(tab.name, count?.let(::formatCount)).joinToString(" ")
                    }
                    Tabs(tabs, model.tab, { model.tab = it }, Modifier.padding(top = 14.dp))
                }
            }
            when (model.tab) {
                SearchTab.Books -> {
                    itemsIndexed(model.results, key = { _, r -> r.hardcoverId?.toString() ?: r.openLibraryWorkId.orEmpty() }) { index, result ->
                        if (index > 0) HorizontalDivider(color = Carrel.colors.rule)
                        ResultCard(result, openBook, openSeries)
                    }
                    if (model.loading) {
                        items(if (model.results.isEmpty()) 4 else 1) { ResultSkeleton() }
                    }
                    if (model.found == 0) item { Muted("No books found.") }
                    model.error?.let { message ->
                        item { ErrorNotice(message, { model.loadMore() }) }
                    }
                }
                SearchTab.Authors -> matches(model.authors, "No authors found.", model::loadAuthors) { AuthorRow(it, openAuthor) }
                SearchTab.Readers ->
                    matches(model.readers, "No readers found. Only public profiles show here.", model::loadReaders) { ReaderRow(it, openReader) }
            }
        }
    }
}

/** The Authors or Readers tab: a row for each one found. */
private fun <T> LazyListScope.matches(matches: Matches<T>, none: String, retry: () -> Unit, row: @Composable (T) -> Unit) {
    when {
        matches.error != null -> item { ErrorNotice(matches.error, retry) }
        matches.found == null -> items(4) { ResultSkeleton() }
        matches.found.isEmpty() -> item { Muted(none) }
        else -> items(matches.found) { row(it) }
    }
}

/** The website's header search box: the field and an accent Search button, joined. In the field, the dice (when there's something to pick) and a scan button, for a book's barcode. */
@Composable
private fun SearchBox(text: String, onTextChange: (String) -> Unit, onSearch: () -> Unit, onScan: () -> Unit, onRandomBook: (() -> Unit)?) {
    val colors = Carrel.colors
    Row(Modifier.fillMaxWidth().height(46.dp)) {
        Box(
            Modifier
                .weight(1f)
                .fillMaxSize()
                .border(1.dp, colors.ruleStrong, RoundedCornerShape(topStart = 2.dp, bottomStart = 2.dp))
                .background(colors.paperRaised)
                .padding(horizontal = 13.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            // In a row, so the field ends where the dice and Scan start, however wide the font makes it.
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (text.isEmpty()) {
                        Text("Title, author, or ISBN", style = Carrel.type.body.copy(fontStyle = FontStyle.Italic), color = colors.inkFaint)
                    }
                    BasicTextField(
                        value = text,
                        onValueChange = { if (it.length <= 200) onTextChange(it) },
                        singleLine = true,
                        textStyle = Carrel.type.body.copy(color = colors.ink),
                        cursorBrush = SolidColor(colors.accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (onRandomBook != null) RandomBookButton(onRandomBook)
                Box(
                    Modifier
                        .fillMaxHeight()
                        .clickable(role = Role.Button, onClick = onScan)
                        .padding(start = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(ScanIcon, contentDescription = "Scan a book’s barcode", tint = colors.accent, modifier = Modifier.size(22.dp))
                }
            }
        }
        Box(
            Modifier
                .fillMaxHeight()
                .background(colors.accent, RoundedCornerShape(topEnd = 2.dp, bottomEnd = 2.dp))
                .clickable(role = Role.Button, onClick = onSearch)
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text("SEARCH", style = Carrel.type.monoMedium.copy(letterSpacing = 0.08.em), color = colors.onAccent)
        }
    }
}

/** A barcode in a scanner's corners, for Scan (Material's core icons have none). */
private val ScanIcon: ImageVector by lazy {
    ImageVector.Builder("Scan", 24.dp, 24.dp, 24f, 24f).apply {
        path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.75f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
            // The corners: top left, top right, bottom right, then bottom left.
            moveTo(3f, 7.5f)
            verticalLineTo(3f)
            horizontalLineTo(7.5f)
            moveTo(16.5f, 3f)
            horizontalLineTo(21f)
            verticalLineTo(7.5f)
            moveTo(21f, 16.5f)
            verticalLineTo(21f)
            horizontalLineTo(16.5f)
            moveTo(7.5f, 21f)
            horizontalLineTo(3f)
            verticalLineTo(16.5f)
        }
        path(fill = SolidColor(Color.Black)) {
            // The bars, of different widths, left to right.
            listOf(6.5f to 1.5f, 9f to 1f, 11f to 2f, 14f to 1f, 16f to 1.5f).forEach { (x, width) ->
                moveTo(x, 7.5f)
                horizontalLineTo(x + width)
                verticalLineTo(16.5f)
                horizontalLineTo(x)
                close()
            }
        }
    }.build()
}

private const val RANDOM_BOOK = "Pick a random book"

/** The book the dice opened last, so the next press opens a different one. Kept while the app runs. */
private var lastRandomPick: Int? = null

/** The dice in the search box, named on a long press. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RandomBookButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = { PlainTooltip { Text(RANDOM_BOOK) } },
        state = rememberTooltipState(),
        modifier = modifier,
    ) {
        IconButton(onClick) {
            Icon(DiceIcon, contentDescription = RANDOM_BOOK, tint = Carrel.colors.inkFaint, modifier = Modifier.size(20.dp))
        }
    }
}

/** Before a search: recent searches to repeat, and genres to browse. */
@Composable
private fun Idle(
    recent: List<String>,
    search: (String) -> Unit,
    clearRecent: () -> Unit,
    openGenre: (GenreLink) -> Unit,
    openAllGenres: () -> Unit,
) {
    val genres = rememberLoaded(GENRES_PATH, GenreIndex.serializer()).loaded.data
    Column {
        if (recent.isNotEmpty()) {
            Gap(32)
            SectionTitle("Recent searches")
            Column(Modifier.padding(top = 6.dp)) {
                recent.forEach { q ->
                    Text(
                        q,
                        style = Carrel.type.body,
                        color = Carrel.colors.ink,
                        modifier = Modifier.fillMaxWidth().clickable(role = Role.Button) { search(q) }.padding(vertical = 8.dp),
                    )
                }
                LinkButton("Clear recent searches", clearRecent)
            }
        }
        if (genres != null) {
            Gap(32)
            SectionTitle("Fiction")
            GenreLinks(genres.fiction, openGenre, Modifier.padding(top = 14.dp))
            Gap(32)
            SectionTitle("Nonfiction")
            GenreLinks(genres.nonfiction, openGenre, Modifier.padding(top = 14.dp))
            Gap(16)
            LinkButton("Find another genre →", openAllGenres, color = Carrel.colors.accent)
        }
    }
}

/** An author whose name matches the search: photo, name, and a few of their best-known titles. */
@Composable
private fun AuthorRow(author: AuthorSearchResult, openAuthor: (Int) -> Unit) {
    val colors = Carrel.colors
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button) { openAuthor(author.hardcoverId) }.padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Avatar(author.photoUrl, "Photo of ${author.name}", 48.dp, zoomable = false)
        Column(Modifier.weight(1f)) {
            Text(author.name, style = Carrel.type.heading, color = colors.ink)
            if (author.knownFor.isNotEmpty()) {
                Text(listNames(author.knownFor), style = Carrel.type.body, color = colors.inkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** A reader with a public profile whose username matches, laid out as an author is. */
@Composable
private fun ReaderRow(reader: ReaderSummary, openReader: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button) { openReader(reader.username) }.padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Avatar(reader.avatarUrl, "@${reader.username}’s profile picture", 48.dp, zoomable = false)
        Text("@${reader.username}", style = Carrel.type.heading, color = Carrel.colors.ink, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun ResultCard(result: BookSearchResult, openBook: (String) -> Unit, openSeries: (Int, Int?) -> Unit) {
    val colors = Carrel.colors
    val subtitle = displaySubtitle(result.title, result.subtitle)
    val position = seriesPosition(result.seriesPosition)
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button) { openBook(result.bookPath) }.padding(vertical = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Cover(result.coverUrl, result.title, result.authors.firstOrNull(), 64.dp)
        Column(Modifier.weight(1f)) {
            result.seriesName?.let { name ->
                val seriesId = result.seriesHardcoverId
                Text(
                    (position?.let { "Book $it · " } ?: "") + name,
                    style = Carrel.type.mono,
                    color = colors.accent,
                    modifier = Modifier
                        .padding(bottom = 2.dp)
                        .then(if (seriesId != null) Modifier.clickable(role = Role.Button) { openSeries(seriesId, result.hardcoverId) } else Modifier),
                )
            }
            Text(result.title, style = Carrel.type.heading, color = colors.ink)
            subtitle?.let { Text(it, style = Carrel.type.body.copy(fontStyle = FontStyle.Italic), color = colors.inkSoft) }
            val byline = buildList {
                if (result.authors.isNotEmpty()) add("by ${listNames(result.authors.take(3))}")
                result.releaseYear?.let { add(it.toString()) }
            }.joinToString(" · ")
            if (byline.isNotEmpty()) Text(byline, style = Carrel.type.body, color = colors.inkSoft, modifier = Modifier.padding(top = 4.dp))
            HardcoverRating(result.hardcoverRating, result.hardcoverRatingsCount, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

@Composable
private fun ResultSkeleton() {
    Row(Modifier.fillMaxWidth().padding(vertical = 18.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Box(Modifier.width(64.dp).height(96.dp).background(Carrel.colors.rule))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SkeletonLine(0.8f)
            SkeletonLine(0.5f)
        }
    }
}
