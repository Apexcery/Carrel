import { useEffect, type CSSProperties } from 'react'
import {
  useInfiniteQuery,
  useQuery,
  type InfiniteData,
  type UseInfiniteQueryResult,
  type UseQueryResult,
} from '@tanstack/react-query'
import { Link, useSearchParams } from 'react-router'
import { apiGet } from '../api'
import { useSession } from '../auth'
import { usePageTitle } from '../pageTitle'
import { addRecentSearch } from '../recentSearches'
import { AuthorPhoto } from '../components/AuthorPhoto'
import { Avatar } from '../components/Avatar'
import { Cover } from '../components/Cover'
import { ErrorNotice } from '../components/ErrorNotice'
import { HardcoverRating } from '../components/HardcoverRating'
import { displaySubtitle, listNames, seriesPosition } from '../format'
import { profilePath } from '../shelves'
import type { AuthorSearchResult, BookSearchResponse, BookSearchResult, ReaderSummary } from '../types'

const PAGE_SIZE = 20
const MAX_PAGE = 50

const TABS = [
  { id: 'books', label: 'Books' },
  { id: 'authors', label: 'Authors' },
  { id: 'readers', label: 'Readers' },
] as const
type Tab = (typeof TABS)[number]['id']

/**
 * Books, authors, and readers matching a search, each in a tab with how many were found. All three load at once, so
 * the counts show what's in the other tabs. Opens on Books, or on Readers for a search starting with "@".
 */
export function SearchPage() {
  const [params] = useSearchParams()
  const q = (params.get('q') ?? '').trim()
  // What to look for: the "@" only says to start on Readers.
  const words = q.replace(/^@+/, '').trim()
  const tab: Tab = TABS.find(({ id }) => id === params.get('tab'))?.id ?? (q.startsWith('@') ? 'readers' : 'books')
  const userId = useSession()?.user.id
  usePageTitle('Search')

  // Every search shown here goes into this browser's recent searches, however it was reached.
  useEffect(() => {
    if (words && userId) {
      addRecentSearch(userId, q)
    }
  }, [q, words, userId])

  const books = useInfiniteQuery({
    queryKey: ['search', words],
    queryFn: ({ pageParam }) =>
      apiGet<BookSearchResponse>(`/books/search?q=${encodeURIComponent(words)}&page=${pageParam}`),
    initialPageParam: 1,
    getNextPageParam: (last, pages, lastPage) =>
      last.results.length === PAGE_SIZE && pages.length * PAGE_SIZE < last.found && lastPage < MAX_PAGE
        ? lastPage + 1
        : undefined,
    enabled: words.length > 0,
  })
  const authors = useQuery({
    queryKey: ['author-search', words],
    queryFn: () => apiGet<AuthorSearchResult[]>(`/authors/search?q=${encodeURIComponent(words)}`),
    enabled: words.length > 0,
  })
  const readers = useQuery({
    queryKey: ['reader-search', words],
    queryFn: () => apiGet<ReaderSummary[]>(`/readers?q=${encodeURIComponent(words)}`),
    enabled: words.length > 0,
  })

  if (!words) {
    return <p className="muted">Type something to search for.</p>
  }

  const counts: Record<Tab, number | undefined> = {
    books: books.data?.pages[0]?.found,
    authors: authors.data?.length,
    readers: readers.data?.length,
  }

  return (
    <section className="search">
      <header className="search-header">
        <p className="kicker">Search</p>
        <h1 className="search-title">“{q}”</h1>
      </header>

      <nav className="home-tabs" aria-label="Search results">
        {TABS.map(({ id, label }) => (
          <Link key={id} to={`?q=${encodeURIComponent(q)}&tab=${id}`} aria-current={tab === id ? 'page' : undefined}>
            {label} {counts[id]?.toLocaleString()}
          </Link>
        ))}
      </nav>

      <div className="search-results">
        {tab === 'books' && <BookResults search={books} />}
        {tab === 'authors' && <AuthorResults authors={authors} />}
        {tab === 'readers' && <ReaderResults readers={readers} />}
      </div>
    </section>
  )
}

function BookResults({ search }: { search: UseInfiniteQueryResult<InfiniteData<BookSearchResponse>> }) {
  const results = search.data?.pages.flatMap((p) => p.results) ?? []
  return (
    <>
      {search.isPending && <ResultSkeleton />}
      {search.isError && <ErrorNotice error={search.error} onRetry={() => search.refetch()} />}
      {search.isSuccess && results.length === 0 && <p className="muted">No books found.</p>}

      <ol className="results">
        {results.map((result, index) => (
          <li key={result.hardcoverId ?? result.openLibraryWorkId} style={{ '--i': index % PAGE_SIZE } as CSSProperties}>
            <ResultCard result={result} />
          </li>
        ))}
      </ol>

      {search.hasNextPage && (
        <button
          type="button"
          className="more-button"
          onClick={() => search.fetchNextPage()}
          disabled={search.isFetchingNextPage}
        >
          {search.isFetchingNextPage ? 'Loading…' : 'More results'}
        </button>
      )}
      {search.isFetchNextPageError && <ErrorNotice error={search.error} />}
    </>
  )
}

/** Authors whose names match the search. */
function AuthorResults({ authors }: { authors: UseQueryResult<AuthorSearchResult[]> }) {
  if (authors.isPending) {
    return <ResultSkeleton />
  }
  if (authors.isError) {
    return <ErrorNotice error={authors.error} onRetry={() => authors.refetch()} />
  }
  if (authors.data.length === 0) {
    return <p className="muted">No authors found.</p>
  }

  return (
    <section className="author-results">
      <ul>
        {authors.data.map((author) => (
          <li key={author.hardcoverId}>
            <Link to={`/authors/hardcover/${author.hardcoverId}`} className="author-result">
              <AuthorPhoto url={author.photoUrl} size="small" />
              <span>
                <span className="author-result-name">{author.name}</span>
                {author.knownFor.length > 0 && <span className="author-result-known">{listNames(author.knownFor)}</span>}
              </span>
            </Link>
          </li>
        ))}
      </ul>
    </section>
  )
}

/** Readers with public profiles whose usernames match, laid out as the authors are. */
function ReaderResults({ readers }: { readers: UseQueryResult<ReaderSummary[]> }) {
  if (readers.isPending) {
    return <ResultSkeleton />
  }
  if (readers.isError) {
    return <ErrorNotice error={readers.error} onRetry={() => readers.refetch()} />
  }
  if (readers.data.length === 0) {
    return <p className="muted">No readers found. Only public profiles show here.</p>
  }

  return (
    <section className="author-results">
      <ul>
        {readers.data.map((reader) => (
          <li key={reader.username}>
            <Link to={profilePath(reader.username)} className="author-result">
              <Avatar url={reader.avatarUrl} size="small" />
              <span className="author-result-name">@{reader.username}</span>
            </Link>
          </li>
        ))}
      </ul>
    </section>
  )
}

function ResultCard({ result }: { result: BookSearchResult }) {
  const href = result.hardcoverId
    ? `/books/hardcover/${result.hardcoverId}`
    : `/books/openlibrary/${result.openLibraryWorkId}`
  const subtitle = displaySubtitle(result.title, result.subtitle)
  const position = seriesPosition(result.seriesPosition)

  // The title link stretches over the whole card (see .result-link in styles.css); the series link sits above it.
  return (
    <article className="result">
      <Cover url={result.coverUrl} title={result.title} author={result.authors[0]} size="small" />
      <div className="result-body">
        {result.seriesName && (
          <p className="result-series mono">
            {position ? `Book ${position} · ` : ''}
            {result.seriesHardcoverId ? (
              <Link
                to={`/series/hardcover/${result.seriesHardcoverId}${result.hardcoverId ? `?book=${result.hardcoverId}` : ''}`}
                className="series-link"
              >
                {result.seriesName}
              </Link>
            ) : (
              result.seriesName
            )}
          </p>
        )}
        <h2 className="result-title">
          <Link to={href} className="result-link">
            {result.title}
          </Link>
        </h2>
        {subtitle && <p className="result-subtitle">{subtitle}</p>}
        <p className="result-byline">
          {result.authors.length > 0 && <>by {listNames(result.authors.slice(0, 3))}</>}
          {result.releaseYear && <span className="mono"> · {result.releaseYear}</span>}
        </p>
        <HardcoverRating rating={result.hardcoverRating} count={result.hardcoverRatingsCount} />
      </div>
    </article>
  )
}

function ResultSkeleton() {
  return (
    <ol className="results" aria-busy="true" aria-label="Loading results">
      {Array.from({ length: 4 }, (_, i) => (
        <li key={i} className="result skeleton">
          <div className="cover cover-small" />
          <div className="result-body">
            <div className="skeleton-line wide" />
            <div className="skeleton-line" />
          </div>
        </li>
      ))}
    </ol>
  )
}
