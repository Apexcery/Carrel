import { Link, Navigate, useParams } from 'react-router'
import { Cover } from '../components/Cover'
import { ErrorNotice } from '../components/ErrorNotice'
import { ShelfStrip } from '../components/LibraryShelves'
import { YearFigures } from '../components/YearInBooks'
import { formatDate } from '../format'
import { usePageTitle } from '../pageTitle'
import { useReader } from '../readers'
import { profilePath, readsFinishedIn } from '../shelves'
import type { LibraryItem } from '../types'
import { goalOutcome, reviewYear, yearHighlights, type YearBook } from '../yearReview'
import { NOT_FOUND_TITLE, NotFoundPage } from './NotFoundPage'

const monthName = new Intl.DateTimeFormat(undefined, { month: 'long' })

/**
 * A reader's Year in Review at /@username/year: a look back at the books they finished, open from 25 December to
 * 7 January (see reviewYear). At other times it sends the visitor to the profile, which says when it comes back. Like
 * the profile, anyone can see a public reader's, and only the reader their own private one.
 */
export function YearReviewPage() {
  const handle = useParams().handle ?? ''
  const username = handle.startsWith('@') ? handle.slice(1) : ''
  const year = reviewYear()
  const { reader, isOwn, notFound, error, refetch } = useReader(year === null ? '' : username)
  const name = reader?.username ?? username
  usePageTitle(
    !username || notFound ? NOT_FOUND_TITLE : year === null ? null : `${isOwn ? 'Your' : `@${name}’s`} ${year} in books`,
  )

  if (!username || notFound) {
    return <NotFoundPage />
  }
  if (year === null) {
    return <Navigate to={profilePath(username)} replace state={{ yearReviewClosed: true }} />
  }
  if (error) {
    return <ErrorNotice error={error} onRetry={() => refetch()} />
  }
  if (!reader) {
    return <section aria-busy="true" />
  }

  const { library } = reader
  const highlights = yearHighlights(library, year)
  const goal = reader.goals.find((g) => g.year === year)
  const finished = readsFinishedIn(library, year)
  const before = readsFinishedIn(library, year - 1)

  return (
    <article className="year-review">
      <header className="search-header">
        <p className="mono muted">
          <Link to={profilePath(reader.username)}>@{reader.username}</Link>
        </p>
        <h1 className="search-title">
          {isOwn ? 'Your' : `@${reader.username}’s`} {year} in books
        </h1>
      </header>

      {!highlights ? (
        <p className="muted">No books finished in {year}.</p>
      ) : (
        <>
          <section className="year-review-section">
            <YearFigures items={library} year={year} />
          </section>

          {goal && (
            <section className="year-review-section">
              <h2 className="section-title">Reading goal</h2>
              <p className="goal-count">
                <span className="goal-number">{finished.length}</span> of {goal.books} {goal.books === 1 ? 'book' : 'books'}
              </p>
              <p className="mono">{goalOutcome(finished.length, goal.books, year)}</p>
            </section>
          )}

          {highlights.topRated.length > 0 && (
            <section className="year-review-section">
              <ShelfStrip
                heading={<h2 className="section-title">Top rated</h2>}
                items={highlights.topRated.map((b) => b.item)}
                limit={highlights.topRated.length}
              />
            </section>
          )}

          <section className="year-review-section">
            <h2 className="section-title">Highlights</h2>
            <dl className="year-highlights">
              {highlights.longest && (
                <Highlight label="Longest" book={highlights.longest} detail={pageCount(highlights.longest.item)} />
              )}
              {highlights.shortest && (
                <Highlight label="Shortest" book={highlights.shortest} detail={pageCount(highlights.shortest.item)} />
              )}
              <Highlight label="First finished" book={highlights.first} detail={formatDate(highlights.first.finishedOn)} />
              {highlights.last && (
                <Highlight label="Last finished" book={highlights.last} detail={formatDate(highlights.last.finishedOn)} />
              )}
              <div className="year-highlight">
                <dt>Busiest month</dt>
                <dd>
                  <span className="year-highlight-title">{monthName.format(new Date(2000, highlights.busiestMonth.month, 1))}</span>
                  <span className="mono muted">
                    {highlights.busiestMonth.books} {highlights.busiestMonth.books === 1 ? 'book' : 'books'}
                  </span>
                </dd>
              </div>
            </dl>
          </section>

          {/* Left out when there's nothing to compare with. */}
          {before.length > 0 && (
            <section className="year-review-section">
              <h2 className="section-title">Compared with {year - 1}</h2>
              <ul className="year-compare">
                <li>
                  <Comparison now={finished.length} then={before.length} unit="book" year={year - 1} />
                </li>
                <li>
                  <Comparison now={pages(finished)} then={pages(before)} unit="page" year={year - 1} />
                </li>
              </ul>
            </section>
          )}
        </>
      )}
    </article>
  )
}

/** A book that stands out, with its cover, linking to it. */
function Highlight({ label, book, detail }: { label: string; book: YearBook; detail: string | null }) {
  const { book: b } = book.item
  return (
    <div className="year-highlight">
      <dt>{label}</dt>
      <dd>
        <Link to={`/books/${b.id}`} className="year-highlight-book">
          <Cover url={b.coverUrl} title={b.title} author={b.authors[0]} size="small" />
          <span>
            <span className="year-highlight-title">{b.title}</span>
            {detail && <span className="mono muted">{detail}</span>}
          </span>
        </Link>
      </dd>
    </div>
  )
}

/** E.g. "24 books, up from 18 in 2025". */
function Comparison({ now, then, unit, year }: { now: number; then: number; unit: string; year: number }) {
  const count = (n: number) => `${n.toLocaleString()} ${n === 1 ? unit : `${unit}s`}`
  return (
    <>
      <span className="goal-number">{now.toLocaleString()}</span> {now === 1 ? unit : `${unit}s`},{' '}
      {now === then ? `the same as in ${year}` : `${now > then ? 'up' : 'down'} from ${count(then)} in ${year}`}
    </>
  )
}

function pageCount(item: LibraryItem): string {
  const count = item.book.pageCount!
  return `${count.toLocaleString()} ${count === 1 ? 'page' : 'pages'}`
}

/** Pages read, rereads counting again; books without a page count add none. */
function pages(reads: { item: LibraryItem }[]): number {
  return reads.reduce((sum, r) => sum + (r.item.book.pageCount ?? 0), 0)
}
