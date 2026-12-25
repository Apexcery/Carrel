import { useLayoutEffect, useRef, useState } from 'react'
import { Link, useLocation, useParams } from 'react-router'
import { Avatar } from '../components/Avatar'
import { ErrorNotice } from '../components/ErrorNotice'
import { FollowButton, FollowCounts } from '../components/FollowButton'
import { ImageViewer } from '../components/ImageViewer'
import { CustomShelfTitle, ReadingStrip, ShelfStrip, ShelfTitle } from '../components/LibraryShelves'
import { ReadingGoalPanel } from '../components/ReadingGoal'
import { TimeRead } from '../components/ReadingSessions'
import { ReviewCard } from '../components/Reviews'
import { YearInBooks } from '../components/YearInBooks'
import { YearReviewBanner } from '../components/YearReviewBanner'
import { usePageTitle } from '../pageTitle'
import { useReader } from '../readers'
import { customShelfItems, reviewedItems, reviewsPath, shelfItems } from '../shelves'
import type { LibraryItem, ReadingStatus } from '../types'
import { reviewYear } from '../yearReview'
import { NOT_FOUND_TITLE, NotFoundPage } from './NotFoundPage'

/** Every shelf, Paused included, in this order; Reading shows its books' progress, on cards. */
const SHELVES: ReadingStatus[] = ['reading', 'paused', 'want_to_read', 'read', 'did_not_finish']
/** Books shown on each shelf; the shelf title links to the whole shelf. */
const SHELF_BOOKS = 12
/** More on Read, which runs the full width of two columns on very wide screens (see .profile-shelves). */
const READ_SHELF_BOOKS = 24
/** Newest reviews shown; All reviews has the rest. */
const PROFILE_REVIEWS = 3

/**
 * A reader's profile at /@username: every shelf and their year so far, and their follows. Anyone can see a public
 * profile (and its public custom shelves); a private one its reader and their approved followers. Other signed-in
 * readers see that it's private, and can ask to follow.
 */
export function ProfilePage() {
  const handle = useParams().handle ?? ''
  // The route matches any single segment, so this page also answers addresses that aren't profiles.
  const username = handle.startsWith('@') ? handle.slice(1) : ''
  const { reader, isOwn, restricted, notFound, error, refetch } = useReader(username)
  // The note stays with this history entry, so only while it's still closed.
  const yearReviewClosed =
    (useLocation().state as { yearReviewClosed?: boolean } | null)?.yearReviewClosed && reviewYear() === null
  // Set here for a missing profile too, since this runs after NotFoundPage's own.
  usePageTitle(!username || (notFound && !restricted) ? NOT_FOUND_TITLE : `@${reader?.username ?? restricted?.username ?? username}`)

  if (restricted) {
    return (
      <section className="profile-main">
        <header className="library-header profile-header">
          <Avatar url={null} size="large" />
          <div className="profile-title">
            <ProfileName username={restricted.username} />
          </div>
        </header>
        <p className="muted">This profile is private. Its reader approves who can see it.</p>
        <FollowButton username={restricted.username} follow={restricted.follow} isPublic={false} />
      </section>
    )
  }
  if (!username || notFound) {
    return <NotFoundPage />
  }
  if (error) {
    return <ErrorNotice error={error} onRetry={() => refetch()} />
  }
  if (!reader) {
    return <section aria-busy="true" />
  }

  const { library } = reader
  return (
    <div className="profile-layout">
      <section className="profile-main">
        {/* Sent here from Year in Review while it's closed. */}
        {yearReviewClosed && <p className="notice year-review-banner">Year in Review comes back on 25 December.</p>}
        {isOwn && <YearReviewBanner username={reader.username} />}
        <header className="library-header profile-header">
          <ProfilePicture url={reader.avatarUrl} username={reader.username} />
          <div className="profile-title">
            <ProfileName username={reader.username} />
            {/* Every book in the library, on any shelf. */}
            <p className="muted mono">
              – {library.length} {library.length === 1 ? 'book' : 'books'}
            </p>
          </div>
        </header>
        <div className="profile-follows">
          <FollowCounts username={reader.username} following={reader.followingCount} followers={reader.followersCount} />
          {!isOwn && <FollowButton username={reader.username} follow={reader.follow} isPublic={reader.isPublic} />}
        </div>

        {/* Custom shelves can hold books that aren't in the library. */}
        {library.length === 0 && reader.shelves.every((shelf) => shelf.books.length === 0) ? (
          isOwn ? (
            <p className="muted">
              Nothing on your shelves yet. Books you add to your library will appear here, or{' '}
              <Link to="/settings/import-export" className="series-link">
                import them from Goodreads or StoryGraph
              </Link>
              .
            </p>
          ) : (
            <p className="muted">@{reader.username} hasn’t shelved any books yet.</p>
          )
        ) : (
          <div className="profile-shelves">
            {SHELVES.map((status) => {
              const items = shelfItems(library, status)
              const heading = <ShelfTitle username={reader.username} status={status} count={items.length} level="h2" />
              return (
                <section key={status} className={`shelf shelf-${status}`}>
                  {items.length === 0 ? (
                    <>
                      {heading}
                      <p className="muted">Nothing on this shelf yet.</p>
                    </>
                  ) : status === 'reading' ? (
                    <ReadingStrip heading={heading} items={items} />
                  ) : (
                    <ShelfStrip heading={heading} items={items} limit={status === 'read' ? READ_SHELF_BOOKS : SHELF_BOOKS} />
                  )}
                </section>
              )
            })}
            {/* Others only get the reader's public shelves; their own private ones are marked. */}
            {reader.shelves.map((shelf) => {
              const items = customShelfItems(library, shelf)
              const heading = <CustomShelfTitle username={reader.username} shelf={shelf} count={items.length} level="h2" />
              return (
                <section key={shelf.id} className="shelf shelf-custom">
                  {items.length === 0 ? (
                    <>
                      {heading}
                      <p className="muted">Nothing on this shelf yet.</p>
                    </>
                  ) : (
                    <ShelfStrip heading={heading} items={items} limit={SHELF_BOOKS} />
                  )}
                </section>
              )
            })}
          </div>
        )}

        <ProfileReviews library={library} username={reader.username} isOwn={isOwn} />
      </section>
      <aside className="profile-year">
        <ReadingGoalPanel items={library} goals={reader.goals} username={reader.username} isOwn={isOwn} />
        <YearInBooks items={library} username={reader.username} isOwn={isOwn} />
        {isOwn && <TimeRead />}
      </aside>
    </div>
  )
}

/**
 * The reader's newest reviews, with All reviews for the rest. Visitors only get public ones from the API, and see the
 * section only when there are some.
 */
function ProfileReviews({ library, username, isOwn }: { library: LibraryItem[]; username: string; isOwn: boolean }) {
  const reviews = reviewedItems(library)
  if (reviews.length === 0 && !isOwn) {
    return null
  }
  return (
    <section className="profile-reviews">
      <h2 className="section-title">
        {reviews.length === 0 ? (
          'Reviews'
        ) : (
          <Link to={reviewsPath(username)} className="shelf-title-link">
            Reviews ({reviews.length})
          </Link>
        )}
      </h2>
      {reviews.length === 0 ? (
        <p className="muted">No reviews yet. Write one on a book’s page, under your rating.</p>
      ) : (
        <>
          <div className="review-list">
            {reviews.slice(0, PROFILE_REVIEWS).map((reviewed) => (
              <ReviewCard key={reviewed.item.entry.id} reviewed={reviewed} username={username} isOwn={isOwn} short />
            ))}
          </div>
          {reviews.length > PROFILE_REVIEWS && (
            <Link to={reviewsPath(username)} className="link-button review-all">
              All reviews
            </Link>
          )}
        </>
      )}
    </section>
  )
}

/** The username's sizes, largest first (see .profile-header .library-title). */
const NAME_SIZES = ['display', 'heading', 'body'] as const

/**
 * The reader's @username, on one line: a long one steps down the type scale until it fits rather than running off the
 * page, and anything still too wide at body size is cut off.
 */
function ProfileName({ username }: { username: string }) {
  const ref = useRef<HTMLHeadingElement>(null)
  useLayoutEffect(() => {
    const heading = ref.current
    const header = heading?.closest('.profile-header')
    if (!heading || !header) return
    const fit = () => {
      for (const size of NAME_SIZES) {
        heading.dataset.size = size
        if (heading.scrollWidth <= heading.clientWidth) return
      }
    }
    fit()
    // Again once Literata has loaded, since the fallback font is narrower, and whenever the header's width changes.
    void document.fonts.ready.then(fit)
    const observer = new ResizeObserver(fit)
    observer.observe(header)
    return () => observer.disconnect()
  }, [username])

  return (
    <h1 ref={ref} className="library-title">
      {/* Literata's @ sits low, centred on the lowercase letters; this lines it up with the capitals. */}
      <span className="profile-at">@</span>
      {username}
    </h1>
  )
}

/** The reader's picture, which opens larger when clicked; the silhouette for a reader without one doesn't. */
function ProfilePicture({ url, username }: { url: string | null; username: string }) {
  const [zoomed, setZoomed] = useState(false)
  if (!url) {
    return <Avatar url={null} size="large" />
  }
  return (
    <>
      <button
        type="button"
        className="zoom-button avatar-zoom"
        aria-label={`View @${username}’s picture larger`}
        onClick={() => setZoomed(true)}
      >
        <Avatar url={url} size="large" />
      </button>
      <ImageViewer
        src={url}
        alt={`@${username}’s profile picture`}
        open={zoomed}
        onClose={() => setZoomed(false)}
        round
        crossOrigin="anonymous"
      />
    </>
  )
}
