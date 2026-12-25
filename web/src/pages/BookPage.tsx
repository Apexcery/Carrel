import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Link, useParams } from 'react-router'
import { apiGet } from '../api'
import { useSession } from '../auth'
import { AuthorNames } from '../components/AuthorNames'
import { Cover } from '../components/Cover'
import { ErrorNotice } from '../components/ErrorNotice'
import { GenreLinks } from '../components/GenreLinks'
import { HardcoverRating } from '../components/HardcoverRating'
import { LibraryPanel } from '../components/LibraryPanel'
import { ReadInBrowser } from '../components/ReadInBrowser'
import { BookReadingSessions } from '../components/ReadingSessions'
import { SignInPrompt } from '../components/SignInPrompt'
import { SuggestionShelf, useOwnedHardcoverIds } from '../components/SuggestionShelf'
import { displaySubtitle, formatDate, formatDuration, otherCredits, seriesPosition } from '../format'
import { genreSlug } from '../genres'
import { usePageTitle } from '../pageTitle'
import type { BookDetail, BookSuggestion, Edition, RelatedBooks, SeriesEntry } from '../types'

const EDITIONS_SHOWN = 6
const RELATED_SHOWN = 6

export function BookPage() {
  const { id } = useParams()
  const book = useQuery({
    queryKey: ['book', id],
    queryFn: () => apiGet<BookDetail>(`/books/${id}`),
  })
  usePageTitle(book.data?.title)

  if (book.isError) {
    return <ErrorNotice error={book.error} onRetry={() => book.refetch()} />
  }
  return book.data ? <BookView book={book.data} /> : <BookSkeleton />
}

function BookView({ book }: { book: BookDetail }) {
  const signedIn = Boolean(useSession())
  const credited = book.authors.filter((a) => a.role === 'author')
  const authors = credited.map((a) => a.name)
  const subtitle = displaySubtitle(book.title, book.subtitle)
  const mainSeries = book.series[0]
  const seriesHref = (s: SeriesEntry) =>
    s.hardcoverId ? `/series/hardcover/${s.hardcoverId}${book.hardcoverId ? `?book=${book.hardcoverId}` : ''}` : null

  return (
    <article className="book">
      <div className="book-cover">
        <Cover url={book.coverUrl} title={book.title} author={authors[0]} size="large" zoomable />
      </div>

      <div className="book-main">
        <header className="book-header">
          {mainSeries && (
            <p className="kicker">
              {seriesPosition(mainSeries.position) ? `Book ${seriesPosition(mainSeries.position)} · ` : ''}
              {seriesHref(mainSeries) ? (
                <Link to={seriesHref(mainSeries)!} className="series-link">
                  {mainSeries.name}
                </Link>
              ) : (
                mainSeries.name
              )}
            </p>
          )}
          <h1 className="book-title">{book.title}</h1>
          {subtitle && <p className="book-subtitle">{subtitle}</p>}
          {credited.length > 0 && (
            <p className="book-byline">
              by <AuthorNames authors={credited} />
            </p>
          )}
          {otherCredits(book.authors).map((credit) => (
            <p key={credit} className="book-credit">
              {credit}
            </p>
          ))}
        </header>

        <div className="book-facts">
          <HardcoverRating rating={book.hardcoverRating} count={book.hardcoverRatingsCount} hardcoverId={book.hardcoverId} />
          {book.firstPublishedYear && <span className="mono">First published {book.firstPublishedYear}</span>}
        </div>

        <ReadInBrowser bookId={book.id} />

        {signedIn ? (
          <>
            <LibraryPanel book={book} />
            <BookReadingSessions key={book.id} bookId={book.id} />
          </>
        ) : (
          <SignInPrompt title="Add to your library" panel>Sign in to shelve this book, rate it, and track your progress.</SignInPrompt>
        )}

        {book.genres.length > 0 && (
          <GenreLinks genres={book.genres.map((name) => ({ name, slug: genreSlug(name) }))} label="Genres" />
        )}

        {book.description && (
          <Description text={book.description} source={book.descriptionSource} url={book.descriptionUrl} />
        )}

        {book.series.length > 0 && (
          <section className="book-section">
            <h2 className="section-title">{book.series.length === 1 ? 'Series' : 'Series it belongs to'}</h2>
            <ul className="series-list">
              {book.series.map((s) => (
                <li key={s.id}>
                  <span className="mono series-number">{seriesPosition(s.position) ?? '–'}</span>
                  {seriesHref(s) ? (
                    <Link to={seriesHref(s)!} className="series-list-link">
                      {s.name}
                      <span className="mono series-list-cta">See the whole series →</span>
                    </Link>
                  ) : (
                    s.name
                  )}
                </li>
              ))}
            </ul>
          </section>
        )}

        {book.editions.length > 0 && <Editions editions={book.editions} />}

        <RelatedSections bookId={book.id} />
      </div>
    </article>
  )
}

/** More by the book's author and books like it, leaving out any the reader already has. Hidden if they fail to load. */
function RelatedSections({ bookId }: { bookId: number }) {
  const related = useQuery({
    queryKey: ['related', bookId],
    queryFn: () => apiGet<RelatedBooks>(`/books/${bookId}/related`),
  })
  const owned = useOwnedHardcoverIds()
  if (!related.data || !owned) {
    return null
  }
  const notOwned = (books: BookSuggestion[]) => books.filter((b) => !owned.has(b.hardcoverId))

  return (
    <>
      {related.data.author && (
        <SuggestionShelf
          title={`More by ${related.data.author}`}
          titleHref={related.data.authorHardcoverId ? `/authors/hardcover/${related.data.authorHardcoverId}` : undefined}
          books={notOwned(related.data.byAuthor)}
          limit={RELATED_SHOWN}
        />
      )}
      <SuggestionShelf title="Readers might also like" books={notOwned(related.data.similar)} limit={RELATED_SHOWN} />
    </>
  )
}

function Description({ text, source, url }: { text: string; source: BookDetail['descriptionSource']; url: string | null }) {
  const paragraphs = text.split(/\n\s*\n/).map((p) => p.trim()).filter(Boolean)
  const sourceName = { hardcover: 'Hardcover', open_library: 'Open Library', google_books: 'Google Books' }

  return (
    <section className="description">
      {paragraphs.map((p, i) => (
        <p key={i}>{p}</p>
      ))}
      {source && (
        <p className="source-note mono">
          {/* Carrel trims the marketing from descriptions; Google Books asks for a link to the book. */}
          Description adapted from{' '}
          {url ? (
            <a href={url} target="_blank" rel="noreferrer">
              {sourceName[source]}
            </a>
          ) : (
            sourceName[source]
          )}
        </p>
      )}
    </section>
  )
}

function Editions({ editions }: { editions: Edition[] }) {
  const [showAll, setShowAll] = useState(false)
  const shown = showAll ? editions : editions.slice(0, EDITIONS_SHOWN)

  return (
    <section className="book-section">
      <h2 className="section-title">Editions</h2>
      <ul className="catalogue">
        {shown.map((edition) => (
          <li key={edition.id} className="catalogue-card">
            <span className="catalogue-format">{formatLabel(edition.format)}</span>
            <span className="catalogue-publisher">{edition.publisher ?? 'Unknown publisher'}</span>
            <span className="catalogue-detail mono">
              {[
                formatDate(edition.releaseDate),
                edition.pageCount ? `${edition.pageCount} pp.` : null,
                edition.audioSeconds ? formatDuration(edition.audioSeconds) : null,
                edition.language?.toUpperCase(),
              ]
                .filter(Boolean)
                .join(' · ')}
            </span>
            {(edition.isbn13 ?? edition.isbn10) && (
              <span className="catalogue-isbn mono">ISBN {edition.isbn13 ?? edition.isbn10}</span>
            )}
          </li>
        ))}
      </ul>
      {editions.length > EDITIONS_SHOWN && (
        <button type="button" className="link-button" onClick={() => setShowAll(!showAll)}>
          {showAll ? 'Show fewer editions' : `Show all ${editions.length} editions`}
        </button>
      )}
    </section>
  )
}

function formatLabel(format: Edition['format']): string {
  switch (format) {
    case 'print':
      return 'Print'
    case 'ebook':
      return 'Ebook'
    case 'audio':
      return 'Audiobook'
    default:
      return 'Edition'
  }
}

export function BookSkeleton() {
  return (
    <article className="book skeleton" aria-busy="true" aria-label="Loading book">
      <div className="book-cover">
        <div className="cover cover-large" />
      </div>
      <div className="book-main">
        <div className="skeleton-line short" />
        <div className="skeleton-line title" />
        <div className="skeleton-line" />
        <div className="skeleton-line wide" />
        <div className="skeleton-line wide" />
      </div>
    </article>
  )
}
