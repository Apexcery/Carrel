import { useState } from 'react'
import { Link } from 'react-router'
import { formatLongDate, listNames } from '../format'
import { CONTACT_EMAIL } from '../legal'
import { reviewsPath, type ReviewedItem } from '../shelves'
import type { LibraryItem, Review } from '../types'
import { Cover } from './Cover'
import { StarDisplay } from './StarRating'

/** Longer reviews are cut here on the profile and in the feed, with "Read more" for the rest. */
const SHORT_REVIEW = 600

/** "Reviewed 3 December 2026 · Edited 4 December 2026". */
export function ReviewDates({ review }: { review: Review }) {
  return (
    <span className="review-dates mono">
      Reviewed {formatLongDate(review.reviewedAt)}
      {review.editedAt && ` · Edited ${formatLongDate(review.editedAt)}`}
    </span>
  )
}

/**
 * The review's text with its line breaks, never as HTML. Visitors see a review with spoilers only once they ask to;
 * `short` cuts a long one, with "Read more" for the rest.
 */
export function ReviewText({ review, hideSpoilers, short = false }: { review: Review; hideSpoilers: boolean; short?: boolean }) {
  const [revealed, setRevealed] = useState(false)
  const [expanded, setExpanded] = useState(false)
  if (hideSpoilers && review.containsSpoilers && !revealed) {
    return (
      <p className="review-spoiler muted">
        This review contains spoilers.{' '}
        <button type="button" className="link-button" onClick={() => setRevealed(true)}>
          Show it
        </button>
      </p>
    )
  }
  if (short && !expanded && review.text.length > SHORT_REVIEW) {
    // Cut at a space, so no word is split.
    const cut = review.text.lastIndexOf(' ', SHORT_REVIEW)
    return (
      <p className="review-text">
        {review.text.slice(0, cut > 0 ? cut : SHORT_REVIEW).trimEnd()}…{' '}
        <button type="button" className="link-button" onClick={() => setExpanded(true)}>
          Read more
        </button>
      </p>
    )
  }
  return <p className="review-text">{review.text}</p>
}

/** Emails Carrel about another reader's review, naming the reader and the book (whose page address has its id). */
export function ReportReview({ username, book }: { username: string; book: LibraryItem['book'] }) {
  if (!CONTACT_EMAIL) {
    return null
  }
  const origin = window.location.origin
  const subject = `Report a review by @${username}`
  const body =
    `@${username}’s review of ${book.title} (${origin}/books/${book.id}), on ${origin}${reviewsPath(username)}\n\n` +
    'What’s wrong with it:\n'
  return (
    <a
      className="link-button review-report"
      href={`mailto:${CONTACT_EMAIL}?subject=${encodeURIComponent(subject)}&body=${encodeURIComponent(body)}`}
    >
      Report
    </a>
  )
}

/**
 * A review on a profile or the reader's reviews page, with its book. The reader sees which of theirs are private or
 * hold spoilers; visitors see the spoiler warning instead, and can report it.
 */
export function ReviewCard({
  reviewed: { item, review },
  username,
  isOwn,
  short = false,
}: {
  reviewed: ReviewedItem
  username: string
  isOwn: boolean
  short?: boolean
}) {
  const { book } = item
  return (
    <article className="review-card">
      <Link to={`/books/${book.id}`} tabIndex={-1} aria-hidden="true">
        <Cover url={book.coverUrl} title={book.title} author={book.authors[0]} size="small" />
      </Link>
      <div className="review-card-body">
        <h3 className="review-card-title">
          <Link to={`/books/${book.id}`}>{book.title}</Link>
        </h3>
        {book.authors.length > 0 && <p className="review-card-byline">{listNames(book.authors)}</p>}
        <p className="review-meta">
          {item.entry.rating != null && <StarDisplay value={item.entry.rating} />}
          <ReviewDates review={review} />
          {isOwn && review.isPrivate && <span className="mono shelf-private">Private</span>}
          {isOwn && review.containsSpoilers && <span className="mono shelf-private">Contains spoilers</span>}
        </p>
        <ReviewText review={review} hideSpoilers={!isOwn} short={short} />
        {!isOwn && <ReportReview username={username} book={book} />}
      </div>
    </article>
  )
}
