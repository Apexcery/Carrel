package uk.co.zenithal.carrel.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.toRoute
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import uk.co.zenithal.carrel.LocalContainer
import uk.co.zenithal.carrel.auth.Session
import uk.co.zenithal.carrel.data.Destination
import uk.co.zenithal.carrel.data.FollowListKind
import uk.co.zenithal.carrel.data.OWN_FOLLOWS_PATH
import uk.co.zenithal.carrel.data.OwnFollows
import uk.co.zenithal.carrel.data.GenreLink
import uk.co.zenithal.carrel.data.LIBRARY_PATH
import uk.co.zenithal.carrel.data.LibrarySerializer
import uk.co.zenithal.carrel.data.ReadingStatus
import uk.co.zenithal.carrel.data.Profile
import uk.co.zenithal.carrel.ui.book.BookReadingSessions
import uk.co.zenithal.carrel.ui.book.BookScreen
import uk.co.zenithal.carrel.ui.book.FindBookScreen
import uk.co.zenithal.carrel.ui.book.ShelfPanelSignedOut
import uk.co.zenithal.carrel.ui.browse.AuthorScreen
import uk.co.zenithal.carrel.ui.browse.GenreScreen
import uk.co.zenithal.carrel.ui.browse.GenresScreen
import uk.co.zenithal.carrel.ui.browse.SeriesScreen
import uk.co.zenithal.carrel.ui.home.HomeScreen
import uk.co.zenithal.carrel.ui.you.FollowListScreen
import uk.co.zenithal.carrel.ui.you.FollowRequestsScreen
import uk.co.zenithal.carrel.ui.you.ProfileSection
import uk.co.zenithal.carrel.ui.you.ReaderCustomShelfScreen
import uk.co.zenithal.carrel.ui.you.ReaderScreen
import uk.co.zenithal.carrel.ui.you.ReaderShelfScreen
import uk.co.zenithal.carrel.ui.you.ReviewsScreen
import uk.co.zenithal.carrel.ui.you.YearReviewScreen
import uk.co.zenithal.carrel.ui.library.CustomShelfScreen
import uk.co.zenithal.carrel.ui.library.LibraryScreen
import uk.co.zenithal.carrel.ui.reading.AddBookScreen
import uk.co.zenithal.carrel.ui.reading.CatalogueScreen
import uk.co.zenithal.carrel.ui.reading.LibraryFormScreen
import uk.co.zenithal.carrel.ui.reading.LinkBookScreen
import uk.co.zenithal.carrel.ui.reading.PhoneBooksScreen
import uk.co.zenithal.carrel.ui.reading.ReadOnPhone
import uk.co.zenithal.carrel.ui.reading.ReadingScreen
import uk.co.zenithal.carrel.ui.library.ShelfPanel
import uk.co.zenithal.carrel.ui.library.ShelfScreen
import uk.co.zenithal.carrel.ui.search.SearchScreen
import uk.co.zenithal.carrel.ui.settings.AccountSettings
import uk.co.zenithal.carrel.ui.settings.AppearanceSettings
import uk.co.zenithal.carrel.ui.settings.ImportExportSettings
import uk.co.zenithal.carrel.ui.settings.SettingsButton
import uk.co.zenithal.carrel.ui.settings.SettingsScreen
import uk.co.zenithal.carrel.ui.settings.SettingsSection
import uk.co.zenithal.carrel.ui.auth.SignInMode
import uk.co.zenithal.carrel.ui.auth.SignInScreen
import uk.co.zenithal.carrel.ui.components.Gap
import uk.co.zenithal.carrel.ui.components.LinkButton
import uk.co.zenithal.carrel.ui.components.SectionTitle
import uk.co.zenithal.carrel.ui.components.SignInPrompt
import uk.co.zenithal.carrel.ui.theme.Carrel
import kotlin.reflect.KClass

@Serializable data object HomeRoute
@Serializable data object SearchRoute
@Serializable data object LibraryRoute
@Serializable data object YouRoute
// The mode goes by name: release builds rename classes, and navigation couldn't then find an enum argument's class.
@Serializable data class SignInRoute(val mode: String) {
    constructor(mode: SignInMode) : this(mode.name)
}
/**
 * A book by the API path that loads it: /books/12, /books/hardcover/123, or /books/openlibrary/OL1W. `finished` opens
 * the finished sheet, for a book just marked as read in the reader.
 */
@Serializable data class BookRoute(val path: String, val finished: Boolean = false)
@Serializable data class SeriesRoute(val hardcoverId: Int, val fromBook: Int? = null)
@Serializable data class AuthorRoute(val hardcoverId: Int)
@Serializable data class GenreRoute(val slug: String)
@Serializable data object GenresRoute
/** One of the reader's shelves, by its slug (want-to-read), not the enum, for the same reason as SignInRoute. */
@Serializable data class ShelfRoute(val slug: String)
/** One of the reader's custom shelves, by id. */
@Serializable data class CustomShelfRoute(val id: Long)
@Serializable data object SettingsRoute
@Serializable data object AccountSettingsRoute
@Serializable data object ImportExportRoute
@Serializable data object AppearanceRoute
/** Another reader's profile, and one of their shelves (by slug, as ShelfRoute). */
@Serializable data class ReaderRoute(val username: String)
@Serializable data class ReaderShelfRoute(val username: String, val slug: String)
@Serializable data class ReaderCustomShelfRoute(val username: String, val id: Long)
/** A reader's followers or the readers they follow, by FollowListKind's name, as SignInRoute. */
@Serializable data class FollowListRoute(val username: String, val kind: String)
/** Requests to follow the signed-in reader. */
@Serializable data object FollowRequestsRoute
/** Anyone's Year in Review, the signed-in reader's own included. */
@Serializable data class YearReviewRoute(val username: String)
@Serializable data class ReviewsRoute(val username: String)
/** A shared or scanned book's ISBN, looked up, then the book opens; or a search for `fallback` (if any) when no book has it. */
@Serializable data class FindBookRoute(val isbn: String, val fallback: String)
/** Reading in Carrel (the Home button): first carrying on with the last book, with `resume`. */
@Serializable data class ReadingRoute(val resume: Boolean = false)
/** Every book on this phone, grouped. */
@Serializable data object PhoneBooksRoute
/** An EPUB being copied onto the phone, by its content URI; then linking it (LinkBookRoute, by PhoneBook id). */
@Serializable data class AddBookRoute(val uri: String)
/** `readAfter`: a book just downloaded, read once it's linked (or not). */
@Serializable data class LinkBookRoute(val phoneBookId: Long, val readAfter: Boolean = false)
/** An online library's catalogue, at its start (no `url`) or a page of it. */
@Serializable data class CatalogueRoute(val libraryId: Long, val url: String? = null, val title: String? = null)
/** Adding an online library (no id) or changing one. */
@Serializable data class LibraryFormRoute(val libraryId: Long? = null)

private data class Tab(val route: Any, val type: KClass<*>, val label: String, val icon: ImageVector)

private val TABS = listOf(
    Tab(HomeRoute, HomeRoute::class, "Home", Icons.Outlined.Home),
    Tab(SearchRoute, SearchRoute::class, "Search", Icons.Outlined.Search),
    Tab(LibraryRoute, LibraryRoute::class, "Library", Icons.AutoMirrored.Outlined.List),
    Tab(YouRoute, YouRoute::class, "You", Icons.Outlined.Person),
)

/**
 * The four tabs, and the pages opened from them. `profile` is null when signed out. `destination` is where a link, a
 * share, or a launcher shortcut is taking the reader, until `onDestinationReached`.
 */
@Composable
fun MainScreen(nav: NavHostController, session: Session, profile: Profile?, destination: Destination?, onDestinationReached: () -> Unit) {
    val context = LocalContext.current
    val paper = Carrel.colors.paper
    val openLegal = { path: String -> openWebsitePage(context, path, paper) }
    val signIn = { mode: SignInMode -> nav.navigate(SignInRoute(mode)) }
    val entry by nav.currentBackStackEntryAsState()
    val signingIn = entry?.destination?.hasRoute(SignInRoute::class) == true
    val openBook = { path: String -> nav.navigate(BookRoute(path)) }
    val openSeries = { id: Int, fromBook: Int? -> nav.navigate(SeriesRoute(id, fromBook)) }
    val openAuthor = { id: Int -> nav.navigate(AuthorRoute(id)) }
    val openGenre = { genre: GenreLink -> nav.navigate(GenreRoute(genre.slug)) }
    // The reader's own profile is the You tab.
    val openReader = { username: String ->
        if (profile?.username.equals(username, ignoreCase = true)) openTab(nav, YouRoute) else nav.navigate(ReaderRoute(username))
    }
    // A search from a link or share, run once the Search tab shows.
    var searchFor by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(destination) {
        if (destination == null) return@LaunchedEffect
        // On a cold start, the NavHost below has no graph until it's first laid out.
        nav.currentBackStackEntryFlow.first()
        val own = { username: String -> profile?.username.equals(username, ignoreCase = true) }
        when (destination) {
            is Destination.Book -> openBook(destination.path)
            is Destination.Series -> openSeries(destination.hardcoverId, destination.fromBook)
            is Destination.Author -> openAuthor(destination.hardcoverId)
            Destination.Genres -> nav.navigate(GenresRoute)
            is Destination.Genre -> nav.navigate(GenreRoute(destination.slug))
            is Destination.Search -> {
                openTab(nav, SearchRoute)
                searchFor = destination.text
            }
            is Destination.Isbn -> nav.navigate(FindBookRoute(destination.isbn, destination.fallback))
            Destination.Library -> openTab(nav, LibraryRoute)
            // The reader's own profile is the You tab, and their shelves are in Library.
            is Destination.Reader -> if (own(destination.username)) openTab(nav, YouRoute) else nav.navigate(ReaderRoute(destination.username))
            is Destination.ReaderShelf ->
                if (own(destination.username)) nav.navigate(ShelfRoute(destination.status.slug)) else nav.navigate(ReaderShelfRoute(destination.username, destination.status.slug))
            is Destination.YearReview -> nav.navigate(YearReviewRoute(destination.username))
            is Destination.Reviews -> nav.navigate(ReviewsRoute(destination.username))
            is Destination.FollowList -> nav.navigate(FollowListRoute(destination.username, destination.kind.name))
            is Destination.ReaderCustomShelf ->
                if (own(destination.username)) nav.navigate(CustomShelfRoute(destination.id)) else nav.navigate(ReaderCustomShelfRoute(destination.username, destination.id))
            is Destination.OwnShelf -> if (profile != null) nav.navigate(ShelfRoute(destination.status.slug)) else openTab(nav, LibraryRoute)
            // Added from another app, it then shows among the reader's books.
            is Destination.AddBook -> {
                nav.navigate(ReadingRoute())
                nav.navigate(AddBookRoute(destination.uri))
            }
            is Destination.Finished -> {
                val path = "/books/${destination.bookId}"
                // The book's page the reader was opened from makes way for the one with the sheet.
                val top = nav.currentBackStackEntry
                val samePage = top != null && top.destination.hasRoute(BookRoute::class) && top.toRoute<BookRoute>().path == path
                nav.navigate(BookRoute(path, finished = true)) {
                    if (samePage) popUpTo(top.destination.id) { inclusive = true }
                }
            }
        }
        onDestinationReached()
    }

    Scaffold(
        containerColor = paper,
        topBar = { if (profile != null) SyncBar() },
        bottomBar = { if (!signingIn) TabBar(nav, signedIn = profile != null) },
    ) { padding ->
        NavHost(nav, startDestination = HomeRoute, modifier = Modifier.padding(padding)) {
            composable<HomeRoute> {
                HomeScreen(
                    signedIn = profile != null,
                    openBook,
                    openReader,
                    { nav.navigate(ReadingRoute(resume = true)) },
                    profile?.username?.let { username -> { nav.navigate(YearReviewRoute(username)) } },
                )
            }
            composable<SearchRoute> {
                SearchScreen(
                    openBook,
                    openSeries,
                    openAuthor,
                    openReader,
                    openGenre,
                    { nav.navigate(GenresRoute) },
                    { isbn -> nav.navigate(FindBookRoute(isbn, fallback = "")) },
                    searchFor,
                ) { searchFor = null }
            }
            composable<BookRoute> { backStackEntry ->
                val route = backStackEntry.toRoute<BookRoute>()
                BookScreen(route.path, openBook, openSeries, openAuthor, openGenre) {
                    if (profile == null) {
                        ShelfPanelSignedOut({ signIn(SignInMode.SignIn) }, { signIn(SignInMode.SignUp) })
                    } else {
                        ShelfPanel(it, openBook, route.finished)
                    }
                    ReadOnPhone(it.id)
                    if (profile != null) BookReadingSessions(it.id)
                }
            }
            composable<SeriesRoute> { backStackEntry ->
                val route = backStackEntry.toRoute<SeriesRoute>()
                SeriesScreen(route.hardcoverId, route.fromBook, openBook)
            }
            composable<AuthorRoute> { backStackEntry ->
                AuthorScreen(backStackEntry.toRoute<AuthorRoute>().hardcoverId, openBook) { id -> openSeries(id, null) }
            }
            composable<GenreRoute> { backStackEntry ->
                GenreScreen(backStackEntry.toRoute<GenreRoute>().slug, openBook, openGenre)
            }
            composable<GenresRoute> {
                GenresScreen(openGenre)
            }
            composable<LibraryRoute> {
                if (profile == null) {
                    TabPage {
                        SignInPrompt(
                            "Your library",
                            "Sign in to keep track of what you’re reading, what you’ve read, and what you want to read next.",
                            { signIn(SignInMode.SignIn) },
                            { signIn(SignInMode.SignUp) },
                        )
                    }
                } else {
                    LibraryScreen(openBook, { status -> nav.navigate(ShelfRoute(status.slug)) }) { id -> nav.navigate(CustomShelfRoute(id)) }
                }
            }
            composable<ShelfRoute> { backStackEntry ->
                val status = ReadingStatus.fromSlug(backStackEntry.toRoute<ShelfRoute>().slug)
                if (profile != null && status != null) ShelfScreen(status.label, status, "Your library", rememberLoaded(LIBRARY_PATH, LibrarySerializer), openBook)
            }
            composable<CustomShelfRoute> { backStackEntry ->
                if (profile != null) CustomShelfScreen(backStackEntry.toRoute<CustomShelfRoute>().id, openBook) { nav.popBackStack() }
            }
            composable<ReaderRoute> { backStackEntry ->
                val username = backStackEntry.toRoute<ReaderRoute>().username
                ReaderScreen(
                    username,
                    openBook,
                    { status -> nav.navigate(ReaderShelfRoute(username, status.slug)) },
                    { nav.navigate(ReviewsRoute(username)) },
                    { id -> nav.navigate(ReaderCustomShelfRoute(username, id)) },
                ) { kind -> nav.navigate(FollowListRoute(username, kind.name)) }
            }
            composable<FollowListRoute> { backStackEntry ->
                val route = backStackEntry.toRoute<FollowListRoute>()
                val own = profile?.username.equals(route.username, ignoreCase = true)
                FollowListScreen(route.username, FollowListKind.valueOf(route.kind), own, openReader)
            }
            composable<FollowRequestsRoute> {
                if (profile != null) FollowRequestsScreen(openReader)
            }
            composable<ReaderShelfRoute> { backStackEntry ->
                val route = backStackEntry.toRoute<ReaderShelfRoute>()
                ReadingStatus.fromSlug(route.slug)?.let { ReaderShelfScreen(route.username, it, openBook) }
            }
            composable<ReaderCustomShelfRoute> { backStackEntry ->
                val route = backStackEntry.toRoute<ReaderCustomShelfRoute>()
                ReaderCustomShelfScreen(route.username, route.id, openBook)
            }
            composable<YearReviewRoute> { backStackEntry ->
                YearReviewScreen(backStackEntry.toRoute<YearReviewRoute>().username, profile, openBook)
            }
            composable<ReviewsRoute> { backStackEntry ->
                ReviewsScreen(backStackEntry.toRoute<ReviewsRoute>().username, profile, openBook)
            }
            composable<FindBookRoute> { backStackEntry ->
                val route = backStackEntry.toRoute<FindBookRoute>()
                FindBookScreen(
                    route.isbn,
                    route.fallback,
                    // Either way, this page goes, so Back doesn't return to it.
                    { path -> nav.navigate(BookRoute(path)) { popUpTo<FindBookRoute> { inclusive = true } } },
                ) { text ->
                    nav.popBackStack()
                    openTab(nav, SearchRoute)
                    searchFor = text
                }
            }
            composable<ReadingRoute> { backStackEntry ->
                ReadingScreen(
                    backStackEntry.toRoute<ReadingRoute>().resume,
                    addBook = { uri -> nav.navigate(AddBookRoute(uri.toString())) },
                    openBook = openBook,
                    linkBook = { id -> nav.navigate(LinkBookRoute(id)) },
                    seeAll = { nav.navigate(PhoneBooksRoute) },
                    openCatalogue = { id, url -> nav.navigate(CatalogueRoute(id, url)) },
                    editLibrary = { id -> nav.navigate(LibraryFormRoute(id)) },
                    linkThenRead = { id -> nav.navigate(LinkBookRoute(id, readAfter = true)) },
                )
            }
            composable<CatalogueRoute> { backStackEntry ->
                val route = backStackEntry.toRoute<CatalogueRoute>()
                CatalogueScreen(
                    route.libraryId,
                    route.url,
                    route.title,
                    openPage = { url, title -> nav.navigate(CatalogueRoute(route.libraryId, url, title)) },
                    editLibrary = { nav.navigate(LibraryFormRoute(route.libraryId)) },
                ) { id -> nav.navigate(LinkBookRoute(id, readAfter = true)) }
            }
            composable<LibraryFormRoute> { backStackEntry ->
                LibraryFormScreen(backStackEntry.toRoute<LibraryFormRoute>().libraryId, onSaved = { nav.popBackStack() }) {
                    // Its catalogue pages go too.
                    nav.popBackStack<ReadingRoute>(inclusive = false)
                }
            }
            composable<PhoneBooksRoute> {
                PhoneBooksScreen(openBook) { id -> nav.navigate(LinkBookRoute(id)) }
            }
            composable<AddBookRoute> { backStackEntry ->
                AddBookScreen(backStackEntry.toRoute<AddBookRoute>().uri, { book ->
                    // A new book is offered a link; either way this page goes, so Back doesn't return to it.
                    if (book.bookId == null) {
                        nav.navigate(LinkBookRoute(book.id)) { popUpTo<AddBookRoute> { inclusive = true } }
                    } else {
                        nav.popBackStack()
                    }
                }) { nav.popBackStack() }
            }
            composable<LinkBookRoute> { backStackEntry ->
                val route = backStackEntry.toRoute<LinkBookRoute>()
                LinkBookScreen(route.phoneBookId, route.readAfter, { nav.popBackStack() }) { nav.popBackStack() }
            }
            composable<YouRoute> {
                TabPage {
                    YouPage(
                        session,
                        profile,
                        signIn,
                        openLegal,
                        { username -> nav.navigate(YearReviewRoute(username)) },
                        openBook,
                        { username -> nav.navigate(ReviewsRoute(username)) },
                        { kind -> profile?.username?.let { nav.navigate(FollowListRoute(it, kind.name)) } },
                        { nav.navigate(FollowRequestsRoute) },
                    ) { nav.navigate(SettingsRoute) }
                }
            }
            composable<SettingsRoute> {
                SettingsScreen((session as? Session.SignedIn)?.email.takeIf { profile != null }) { section ->
                    nav.navigate(
                        when (section) {
                            SettingsSection.Account -> AccountSettingsRoute
                            SettingsSection.ImportExport -> ImportExportRoute
                            SettingsSection.Appearance -> AppearanceRoute
                        },
                    )
                }
            }
            composable<AccountSettingsRoute> {
                if (profile != null && session is Session.SignedIn) {
                    AccountSettings(profile, session.userId, session.email) {
                        // Back to an empty Home, as after signing out.
                        nav.navigate(HomeRoute) { popUpTo(nav.graph.id) { inclusive = true } }
                    }
                }
            }
            composable<ImportExportRoute> {
                if (profile != null) ImportExportSettings(openBook)
            }
            composable<AppearanceRoute> {
                AppearanceSettings()
            }
            composable<SignInRoute> { backStackEntry ->
                // Signing in changes the session; then this page has done its job.
                LaunchedEffect(session) {
                    if (session is Session.SignedIn) nav.popBackStack()
                }
                SignInScreen(SignInMode.valueOf(backStackEntry.toRoute<SignInRoute>().mode), openLegal)
            }
        }
    }
}

@Composable
private fun TabBar(nav: NavHostController, signedIn: Boolean) {
    val colors = Carrel.colors
    // The tab a page was opened from stays selected while it's showing.
    val stack by nav.currentBackStack.collectAsState()
    val current = stack.lastOrNull { e -> TABS.any { e.destination.hasRoute(it.type) } }?.destination
    // Requests to follow the reader, counted on the You tab.
    val requests = rememberLoaded(if (signedIn) OWN_FOLLOWS_PATH else null, OwnFollows.serializer()).loaded.data?.requests?.size ?: 0
    Column {
        HorizontalDivider(color = colors.rule)
        NavigationBar(containerColor = colors.paper, tonalElevation = 0.dp) {
            TABS.forEach { tab ->
                NavigationBarItem(
                    selected = current?.hasRoute(tab.type) == true,
                    onClick = { openTab(nav, tab.route) },
                    icon = {
                        if (tab.route == YouRoute && requests > 0) {
                            BadgedBox(badge = {
                                Badge(containerColor = colors.accent, contentColor = colors.onAccent) {
                                    Text("$requests", modifier = Modifier.semantics { contentDescription = "$requests follow ${if (requests == 1) "request" else "requests"}" })
                                }
                            }) { Icon(tab.icon, contentDescription = null) }
                        } else {
                            Icon(tab.icon, contentDescription = null)
                        }
                    },
                    label = { Text(tab.label.uppercase(), style = Carrel.type.mono.copy(letterSpacing = 0.1.em)) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = colors.accent,
                        selectedTextColor = colors.ink,
                        indicatorColor = colors.paperRaised,
                        unselectedIconColor = colors.inkSoft,
                        unselectedTextColor = colors.inkSoft,
                    ),
                )
            }
        }
    }
}

/** While library changes wait to be sent: how many, and whether that's for want of a signal. */
@Composable
private fun SyncBar() {
    val container = LocalContainer.current
    val colors = Carrel.colors
    val waiting by container.outbox.waitingBooks.collectAsStateWithLifecycle(emptyList())
    val online by container.connectivity.online.collectAsStateWithLifecycle()
    if (waiting.isEmpty()) return
    val count = "${waiting.size} ${if (waiting.size == 1) "change" else "changes"}"
    Column(Modifier.fillMaxWidth().background(colors.paperRaised).statusBarsPadding()) {
        Text(
            if (online) "Syncing $count…" else "Offline · $count to sync",
            style = Carrel.type.mono,
            color = colors.inkSoft,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
        )
        HorizontalDivider(color = colors.rule)
    }
}

/** Opens a tab, as tapping it in the tab bar does. */
private fun openTab(nav: NavHostController, route: Any) {
    nav.navigate(route) {
        // One copy of each tab, keeping its own page as it was (a search, a scroll position).
        popUpTo(nav.graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
    // Always the tab's own page, not a book or shelf that was open on top of it.
    nav.popBackStack(route, inclusive = false)
}

/** A tab's page: paper, the website's 16px gutter, scrolling. */
@Composable
private fun TabPage(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .background(Carrel.colors.paper)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 24.dp),
        content = content,
    )
}

/** The reader's profile, the way into Settings, and the privacy and copyright pages. */
@Composable
private fun YouPage(
    session: Session,
    profile: Profile?,
    signIn: (SignInMode) -> Unit,
    openLegal: (String) -> Unit,
    openYearReview: (username: String) -> Unit,
    openBook: (path: String) -> Unit,
    openReviews: (username: String) -> Unit,
    openFollowList: (FollowListKind) -> Unit,
    openFollowRequests: () -> Unit,
    openSettings: () -> Unit,
) {
    val colors = Carrel.colors
    if (profile != null && session is Session.SignedIn) {
        ProfileSection(
            profile,
            { profile.username?.let(openYearReview) },
            openBook,
            { profile.username?.let(openReviews) },
            openSettings,
            openFollowList,
            openFollowRequests,
        )
    } else {
        // Appearance is in Settings, and needs no account.
        Box(Modifier.fillMaxWidth()) {
            SignInPrompt(
                "Your account",
                "Sign in or create an account to keep a library, set reading goals, and share your profile.",
                { signIn(SignInMode.SignIn) },
                { signIn(SignInMode.SignUp) },
                Modifier.padding(end = 40.dp),
            )
            SettingsButton(openSettings, Modifier.align(Alignment.TopEnd).offset(x = 12.dp, y = (-12).dp))
        }
    }
    Gap(48)
    SectionTitle("About Carrel")
    Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        LinkButton("Terms", { openLegal("/terms") })
        LinkButton("Privacy", { openLegal("/privacy") })
        LinkButton("Copyright", { openLegal("/copyright") })
    }
    Gap(16)
    Text("Book data from Hardcover, Open Library, and Google Books.", style = Carrel.type.mono, color = colors.inkSoft)
}
