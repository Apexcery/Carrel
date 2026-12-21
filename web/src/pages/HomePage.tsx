import { useEffect, useRef, useState, type RefObject } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Link, useSearchParams } from 'react-router'
import { apiGet } from '../api'
import { useSession } from '../auth'
import { ErrorNotice } from '../components/ErrorNotice'
import { FollowingFeed } from '../components/FollowingFeed'
import { GenreLinks } from '../components/GenreLinks'
import { CustomShelfTitle, ReadingStrip, ShelfStrip, ShelfTitle } from '../components/LibraryShelves'
import { SignInPrompt } from '../components/SignInPrompt'
import { SuggestionShelf, SuggestionShelfSkeleton, useOwnedHardcoverIds } from '../components/SuggestionShelf'
import { YearReviewBanner } from '../components/YearReviewBanner'
import { useCustomShelves } from '../customShelves'
import { useGenreIndex } from '../genres'
import { usePageTitle } from '../pageTitle'
import { useProfile } from '../profile'
import { customShelfItems, shelfItems } from '../shelves'
import type {
  BookSuggestion,
  DiscoverShelves,
  GenreIndex,
  GenrePicks,
  LibraryItem,
  ReadingStatus,
  RelatedBooks,
} from '../types'

const SHELVES: ReadingStatus[] = ['want_to_read', 'read', 'did_not_finish']
/** Books shown on each home-page shelf; the shelf title links to the full shelf. */
const SHELF_BOOKS = 9
/** Genres linked from the Discover tab; the rest are on the genres page. */
const DISCOVER_GENRES = 10
/** Books shown in each row of suggestions. */
const SUGGESTIONS_SHOWN = 12
/** The lowest rating that counts as liking a book. */
const FAVOURITE_RATING = 4
/** Ratings below this mean the reader didn't like the book, so it isn't used for suggestions. */
const DISLIKED_BELOW = 3
/** Authors tried in turn for "More by", while the reader has everything by the ones before. */
const FAVOURITE_AUTHORS = 3
/** Gap above the library column while it stays in view; matches .stays-in-view in styles.css. */
const STAYS_IN_VIEW_MARGIN = 24

const TABS = [
  { id: 'for-you', label: 'For you' },
  { id: 'following', label: 'Following' },
  { id: 'discover', label: 'Discover' },
] as const
type Tab = (typeof TABS)[number]['id']

/**
 * The main column has three tabs signed in: For you, suggestions from the reader's library; Following, what the readers
 * they follow have been reading; and Discover, suggestions that are the same for everyone. Signed out, it's just
 * Discover. The reader's library sits on the right.
 */
export function HomePage() {
  const signedIn = Boolean(useSession())
  const username = useProfile().data?.username
  const [params] = useSearchParams()
  const home = useHomeData(signedIn, params.get('tab'))
  const library = useRef<HTMLElement>(null)
  const fits = useFitsInWindow(library)
  usePageTitle()
  return (
    <div className="home-layout">
      <section className="home-main" aria-busy={!home.ready}>
        <h1 className="home-title">What are you reading?</h1>
        <p className="home-lede">Search above by title, author, or ISBN to find a book, its editions, and the series it belongs to.</p>
        {signedIn && username && <YearReviewBanner username={username} />}
        {signedIn && (
          <nav className="home-tabs" aria-label="Home page">
            {TABS.map(({ id, label }) => (
              <Link key={id} to={`?tab=${id}`} aria-current={home.tab === id ? 'page' : undefined}>
                {label}
              </Link>
            ))}
          </nav>
        )}
        {home.tab === 'following' ? (
          <FollowingFeed />
        ) : !home.ready ? (
          <div className="home-shelves">
            {Array.from({ length: 4 }, (_, i) => (
              <SuggestionShelfSkeleton key={i} />
            ))}
          </div>
        ) : home.tab === 'for-you' ? (
          <ForYou next={home.next} moreBy={home.moreBy} because={home.because} genre={home.genre} />
        ) : (
          home.discover && <Discover shelves={home.discover} genres={home.genres} />
        )}
      </section>
      {/* Stays in view while the suggestions scroll past, if it fits in the window (else its end would be unreachable). */}
      <aside ref={library} className={fits ? 'home-library stays-in-view' : 'home-library'} aria-label="Your library">
        {!signedIn ? (
          <SignInPrompt title="Your library">
            Sign in to keep track of what you’re reading, what you’ve read, and what you want to read next.
          </SignInPrompt>
        ) : home.ready ? (
          <Library />
        ) : (
          <LibrarySkeleton />
        )}
      </aside>
    </div>
  )
}

function ForYou({ next, moreBy, because, genre }: Pick<HomeData, 'next' | 'moreBy' | 'because' | 'genre'>) {
  if (!next?.length && !moreBy?.books.length && !because?.books.length && !genre?.books.length) {
    return (
      <p className="muted home-tab-empty">
        Shelve and finish a few books, and suggestions based on them will show up here. Until then, have a look in{' '}
        <Link to="?tab=discover">Discover</Link>.
      </p>
    )
  }
  return (
    <div className="home-shelves">
      {next && <SuggestionShelf title="Next in your series" books={next} limit={SUGGESTIONS_SHOWN} />}
      {moreBy && <SuggestionShelf title={`More by ${moreBy.author}`} books={moreBy.books} limit={SUGGESTIONS_SHOWN} />}
      {because && (
        <SuggestionShelf
          title={`Because you ${because.liked ? 'liked' : 'read'} ${because.title}`}
          books={because.books}
          limit={SUGGESTIONS_SHOWN}
        />
      )}
      {genre && <SuggestionShelf title={`Popular in ${genre.genre}`} books={genre.books} limit={SUGGESTIONS_SHOWN} />}
    </div>
  )
}

function Discover({ shelves, genres }: { shelves: DiscoverShelves; genres: GenreIndex | undefined }) {
  return (
    <>
      {genres && (
        <section className="book-section">
          <h2 className="section-title">Browse by genre</h2>
          <GenreLinks genres={genres.fiction.slice(0, DISCOVER_GENRES)}>
            <li className="genres-more">
              <Link to="/genres">All genres →</Link>
            </li>
          </GenreLinks>
        </section>
      )}
      <div className="home-shelves">
        <SuggestionShelf title="Top rated" books={shelves.topRated} limit={SUGGESTIONS_SHOWN} />
        <SuggestionShelf title="New releases" books={shelves.newReleases} limit={SUGGESTIONS_SHOWN} />
        <SuggestionShelf title="Popular this month" books={shelves.popular} limit={SUGGESTIONS_SHOWN} />
        <SuggestionShelf title="Coming soon" books={shelves.comingSoon} limit={SUGGESTIONS_SHOWN} markUpcoming={false} />
      </div>
    </>
  )
}

/** Whether the element is short enough to fit in the window with a margin, kept up to date as either changes size. */
function useFitsInWindow(ref: RefObject<HTMLElement | null>) {
  const [fits, setFits] = useState(false)
  useEffect(() => {
    const el = ref.current
    if (!el) {
      return
    }
    const measure = () => setFits(el.offsetHeight + 2 * STAYS_IN_VIEW_MARGIN <= window.innerHeight)
    measure()
    const observer = new ResizeObserver(measure)
    observer.observe(el)
    window.addEventListener('resize', measure)
    return () => {
      observer.disconnect()
      window.removeEventListener('resize', measure)
    }
  }, [ref])
  return fits
}

type HomeData = ReturnType<typeof useHomeData>

/**
 * Everything the home page loads: the reader's library and the open tab's suggestions (other tabs load when opened, and
 * Following loads its own). The page waits for all of it so the shelves appear together rather than one by one. A shelf
 * that fails or has nothing to suggest is left out.
 */
function useHomeData(signedIn: boolean, requestedTab: string | null) {
  const library = useQuery({ queryKey: ['library'], queryFn: () => apiGet<LibraryItem[]>('/library'), enabled: signedIn })
  // Signed out there's only Discover. A reader with nothing on their shelves has nothing to base For you on, so they
  // start on Discover too (once the library has loaded and shown that).
  const tab: Tab = !signedIn
    ? 'discover'
    : (TABS.find((t) => t.id === requestedTab)?.id ?? (library.data?.length === 0 ? 'discover' : 'for-you'))

  // Under 'library', so it refreshes whenever the reader's shelves change.
  const next = useQuery({
    queryKey: ['library', 'next-in-series'],
    queryFn: () => apiGet<BookSuggestion[]>('/library/next-in-series'),
    enabled: signedIn && tab === 'for-you',
  })
  const basis = library.data && suggestionBasis(library.data)
  const related = useQuery({
    queryKey: ['related', basis?.item.book.id],
    queryFn: () => apiGet<RelatedBooks>(`/books/${basis!.item.book.id}/related`),
    enabled: Boolean(basis) && tab === 'for-you',
  })
  const owned = useOwnedHardcoverIds()
  // The reader's favourite author, or if they've shelved everything by them, the next favourite, up to three. Each is
  // only asked for once the one before has nothing left. Often the same book as above, so the same request.
  const authorBooks = library.data ? favouriteAuthorBooks(library.data) : []
  const firstAuthor = useMoreByAuthor(authorBooks[0], tab === 'for-you', owned)
  const secondAuthor = useMoreByAuthor(authorBooks[1], tab === 'for-you' && firstAuthor.exhausted, owned)
  const thirdAuthor = useMoreByAuthor(authorBooks[2], tab === 'for-you' && secondAuthor.exhausted, owned)
  // Under 'library', so it refreshes whenever the reader's shelves change.
  const genrePicks = useQuery({
    queryKey: ['library', 'genre-picks'],
    queryFn: () => apiGet<GenrePicks>('/library/genre-picks'),
    enabled: signedIn && tab === 'for-you',
  })
  const discover = useQuery({
    queryKey: ['discover'],
    queryFn: () => apiGet<DiscoverShelves>('/discover'),
    enabled: tab === 'discover',
  })
  const genres = useGenreIndex()
  const authors = [firstAuthor, secondAuthor, thirdAuthor]

  return {
    tab,
    ready: [
      library,
      ...(tab === 'for-you' ? [next, related, ...authors.map((a) => a.query), genrePicks] : []),
      ...(tab === 'discover' ? [discover, genres] : []),
    ].every(settled),
    next: next.data,
    moreBy: authors.find((a) => a.shelf)?.shelf,
    because:
      basis && related.data && owned
        ? {
            title: basis.item.book.title,
            liked: basis.liked,
            books: related.data.similar.filter((b) => !owned.has(b.hardcoverId)),
          }
        : undefined,
    genre:
      genrePicks.data?.genre && owned
        ? { genre: genrePicks.data.genre, books: genrePicks.data.books.filter((b) => !owned.has(b.hardcoverId)) }
        : undefined,
    discover: discover.data,
    genres: genres.data,
  }
}

/**
 * The book to base "Because you…" suggestions on: the most recently finished book the reader rated 4 stars or more,
 * else (for readers who don't rate) the most recently finished book they didn't rate below 3.
 */
function suggestionBasis(items: LibraryItem[]): { item: LibraryItem; liked: boolean } | undefined {
  // Reads come newest first; books without a finish date fall back to when the entry last changed.
  const finished = (item: LibraryItem) => item.entry.reads[0]?.finishedOn ?? item.entry.updatedAt
  const read = items
    .filter((item) => item.entry.status === 'read')
    .sort((a, b) => finished(b).localeCompare(finished(a)))
  const favourite = read.find((item) => (item.entry.rating ?? 0) >= FAVOURITE_RATING)
  if (favourite) {
    return { item: favourite, liked: true }
  }
  const latest = read.find((item) => item.entry.rating === null || item.entry.rating >= DISLIKED_BELOW)
  return latest && { item: latest, liked: false }
}

/** Finished, failed, or not needed (a query that isn't enabled sits pending but idle). */
function settled(query: { isPending: boolean; fetchStatus: string }) {
  return !query.isPending || query.fetchStatus === 'idle'
}

/**
 * More by the author of this library book, leaving out books the reader has. Exhausted when there's nothing to show:
 * no such book, the request failed, or the reader already has everything listed.
 */
function useMoreByAuthor(item: LibraryItem | undefined, enabled: boolean, owned: Set<number> | null) {
  const query = useQuery({
    queryKey: ['related', item?.book.id],
    queryFn: () => apiGet<RelatedBooks>(`/books/${item!.book.id}/related`),
    enabled: enabled && Boolean(item),
  })
  const books = query.data && owned ? query.data.byAuthor.filter((b) => !owned.has(b.hardcoverId)) : undefined
  const author = query.data?.author
  return {
    query,
    shelf: author && books && books.length > 0 ? { author, books } : undefined,
    exhausted: !item || query.isError || (query.isSuccess && (!author || books?.length === 0)),
  }
}

/**
 * Books by the reader's favourite authors, one each, best first, to find more by them: authors ranked by books read or
 * being read (ties go to the higher average rating), each with the book the reader finished or changed most recently.
 */
function favouriteAuthorBooks(items: LibraryItem[]): LibraryItem[] {
  const byAuthor = new Map<string, LibraryItem[]>()
  for (const item of items) {
    const author = item.book.authors[0]
    if (author && (item.entry.status === 'read' || item.entry.status === 'reading')) {
      byAuthor.set(author, [...(byAuthor.get(author) ?? []), item])
    }
  }
  const averageRating = (books: LibraryItem[]) => {
    const ratings = books.flatMap((b) => b.entry.rating ?? [])
    return ratings.length > 0 ? ratings.reduce((sum, r) => sum + r, 0) / ratings.length : 0
  }
  const latest = (item: LibraryItem) => item.entry.reads[0]?.finishedOn ?? item.entry.updatedAt
  return [...byAuthor.values()]
    .sort((a, b) => b.length - a.length || averageRating(b) - averageRating(a))
    .slice(0, FAVOURITE_AUTHORS)
    .map((books) => books.sort((a, b) => latest(b).localeCompare(latest(a)))[0])
}

function LibrarySkeleton() {
  return (
    <div className="skeleton" aria-hidden="true">
      <div className="skeleton-line title" />
      <div className="skeleton-line short" />
      <SuggestionShelfSkeleton />
    </div>
  )
}

function Library() {
  const library = useQuery({ queryKey: ['library'], queryFn: () => apiGet<LibraryItem[]>('/library') })
  // Shelves with books follow the status shelves once they've loaded; they're left out if they fail.
  const shelves = useCustomShelves()
  // Signed in, so the profile has loaded (see App).
  const username = useProfile().data!.username!

  if (library.isError) {
    return <ErrorNotice error={library.error} onRetry={() => library.refetch()} />
  }
  if (!library.data) {
    return <div aria-busy="true" />
  }

  const reading = shelfItems(library.data, 'reading')

  return (
    <>
      <header className="library-header">
        <h2 className="library-title">Your library</h2>
        <p className="muted mono">
          {library.data.length} {library.data.length === 1 ? 'book' : 'books'}
        </p>
      </header>

      {library.data.length === 0 && (
        <p className="muted">
          Nothing on your shelves yet. Books you add to your library will appear here, or{' '}
          <Link to="/settings/import-export" className="series-link">
            import them from Goodreads or StoryGraph
          </Link>
          .
        </p>
      )}

      {reading.length > 0 && (
        <section className="shelf">
          <ReadingStrip
            heading={<ShelfTitle username={username} status="reading" count={reading.length} level="h3" />}
            items={reading}
          />
        </section>
      )}

      {SHELVES.map((status) => {
        const items = shelfItems(library.data, status)
        return (
          items.length > 0 && (
            <section key={status} className="shelf">
              <ShelfStrip
                heading={<ShelfTitle username={username} status={status} count={items.length} level="h3" />}
                items={items}
                limit={SHELF_BOOKS}
              />
            </section>
          )
        )
      })}

      {shelves.data?.map((shelf) => {
        const items = customShelfItems(library.data, shelf)
        return (
          items.length > 0 && (
            <section key={shelf.id} className="shelf">
              <ShelfStrip
                heading={<CustomShelfTitle username={username} shelf={shelf} count={items.length} level="h3" />}
                items={items}
                limit={SHELF_BOOKS}
              />
            </section>
          )
        )
      })}
    </>
  )
}
