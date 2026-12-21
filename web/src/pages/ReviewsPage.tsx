import { Link, useParams } from 'react-router'
import { ErrorNotice } from '../components/ErrorNotice'
import { ReviewCard } from '../components/Reviews'
import { usePageTitle } from '../pageTitle'
import { useReader } from '../readers'
import { profilePath, reviewedItems } from '../shelves'
import { NOT_FOUND_TITLE, NotFoundPage } from './NotFoundPage'

/**
 * Every review a reader has written, newest first, at /@username/reviews. Visitors see a public profile's public
 * reviews; the reader also sees their private ones, marked.
 */
export function ReviewsPage() {
  const handle = useParams().handle ?? ''
  const username = handle.startsWith('@') ? handle.slice(1) : ''
  const { reader, isOwn, notFound, error, refetch } = useReader(username)
  // Set here for a missing profile too, since this runs after NotFoundPage's own.
  usePageTitle(!username || notFound ? NOT_FOUND_TITLE : isOwn || !reader ? 'Your reviews' : `@${reader.username} · Reviews`)

  if (!username || notFound) {
    return <NotFoundPage />
  }
  if (error) {
    return <ErrorNotice error={error} onRetry={() => refetch()} />
  }
  if (!reader) {
    return <section aria-busy="true" />
  }

  const reviews = reviewedItems(reader.library)
  return (
    <section className="shelf-page">
      <header className="search-header">
        <p className="kicker">
          <Link to={profilePath(reader.username)} className="series-link">
            @{reader.username}
          </Link>
        </p>
        <h1 className="search-title">Reviews</h1>
        <p className="muted mono">
          {reviews.length} {reviews.length === 1 ? 'review' : 'reviews'}
        </p>
      </header>
      {reviews.length === 0 ? (
        <p className="muted">
          {isOwn ? 'No reviews yet. Write one on a book’s page, under your rating.' : `@${reader.username} hasn’t reviewed any books yet.`}
        </p>
      ) : (
        <div className="review-list">
          {reviews.map((reviewed) => (
            <ReviewCard key={reviewed.item.entry.id} reviewed={reviewed} username={reader.username} isOwn={isOwn} />
          ))}
        </div>
      )}
    </section>
  )
}
