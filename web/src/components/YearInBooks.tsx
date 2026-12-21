import { readsFinishedIn } from '../shelves'
import type { LibraryItem } from '../types'
import { Tooltip } from './Tooltip'

const THIS_YEAR = new Date().getFullYear()
const MONTHS = Array.from({ length: 12 }, (_, month) => new Date(2000, month, 1))
const monthName = new Intl.DateTimeFormat(undefined, { month: 'long' })
const monthLetter = new Intl.DateTimeFormat(undefined, { month: 'narrow' })
/** Titles listed in a month's tooltip before "and N more". */
const TOOLTIP_TITLES = 4

/** A reader's year so far, on their profile (see YearFigures). */
export function YearInBooks({ items, username, isOwn }: { items: LibraryItem[]; username: string; isOwn: boolean }) {
  return (
    <section className="year-in-books">
      <h2 className="section-title">{isOwn ? `Your ${THIS_YEAR}` : `@${username}’s ${THIS_YEAR}`}</h2>
      {readsFinishedIn(items, THIS_YEAR).length === 0 ? (
        <p className="muted">Nothing finished yet this year.{isOwn && ' Books you mark as read will add up here.'}</p>
      ) : (
        <YearFigures items={items} year={THIS_YEAR} />
      )}
    </section>
  )
}

/**
 * A year's books finished (rereads count again), pages read, average rating, and books finished each month, with their
 * titles on hover or focus. Pages come from each book's edition, so books without a page count add none. Shown on the
 * profile and in Year in Review.
 */
export function YearFigures({ items, year }: { items: LibraryItem[]; year: number }) {
  const finished = readsFinishedIn(items, year).map(({ item, finishedOn }) => ({
    item,
    month: Number(finishedOn.slice(5, 7)) - 1,
  }))
  const perMonth = MONTHS.map((_, month) => finished.filter((f) => f.month === month).length)
  const most = Math.max(...perMonth, 1)
  const pages = finished.reduce((sum, f) => sum + (f.item.book.pageCount ?? 0), 0)
  const ratings = [...new Set(finished.map((f) => f.item))].flatMap((item) => item.entry.rating ?? [])
  const averageRating = ratings.length > 0 ? ratings.reduce((sum, r) => sum + r, 0) / ratings.length : null

  return (
    <>
      <dl className="year-stats">
        <div>
          <dt>Books finished</dt>
          <dd>{finished.length}</dd>
        </div>
        <div>
          <dt>Pages read</dt>
          <dd>{pages.toLocaleString()}</dd>
        </div>
        {/* Left out until at least one of the year's books has a rating. */}
        {averageRating !== null && (
          <div>
            <dt>Average rating</dt>
            <dd>{averageRating.toFixed(1)}</dd>
          </div>
        )}
      </dl>
      <ol className="year-months" aria-label="Books finished each month">
        {MONTHS.map((date, month) => {
          const titles = finished.filter((f) => f.month === month).map((f) => f.item.book.title)
          const count = titles.length === 0 ? 'none finished' : `${titles.length} ${titles.length === 1 ? 'book' : 'books'}`
          const summary = `${monthName.format(date)}: ${count}`
          return (
            <Tooltip
              key={month}
              content={
                <>
                  <span className="year-tooltip-heading">
                    {monthName.format(date)} · {count}
                  </span>
                  {titles.slice(0, TOOLTIP_TITLES).map((title, i) => (
                    <span key={i} className="year-tooltip-title">
                      {title}
                    </span>
                  ))}
                  {titles.length > TOOLTIP_TITLES && (
                    <span className="year-tooltip-more">and {titles.length - TOOLTIP_TITLES} more</span>
                  )}
                </>
              }
            >
              <li
                className="year-month-column"
                tabIndex={titles.length > 0 ? 0 : undefined}
                aria-label={titles.length > 0 ? `${summary}: ${titles.join('; ')}` : summary}
              >
                <span className="year-bar-track">
                  {titles.length > 0 && <span className="year-bar" style={{ height: `${(titles.length / most) * 100}%` }} />}
                </span>
                <span className="year-month mono" aria-hidden="true">
                  {monthLetter.format(date)}
                </span>
              </li>
            </Tooltip>
          )
        })}
      </ol>
    </>
  )
}
