import { useInfiniteQuery } from '@tanstack/react-query'
import { Link } from 'react-router'
import { apiGet } from '../api'
import { FEED_KEY, useOwnFollows } from '../follows'
import { formatLongDate, listNames } from '../format'
import { profilePath } from '../shelves'
import type { ActivityKind, Feed, FeedItem } from '../types'
import { Avatar } from './Avatar'
import { Cover } from './Cover'
import { ErrorNotice } from './ErrorNotice'
import { ReportReview, ReviewText } from './Reviews'
import { StarDisplay } from './StarRating'

const DID: Record<ActivityKind, string> = {
  started: 'started reading',
  finished: 'finished',
  did_not_finish: 'didn’t finish',
  reviewed: 'reviewed',
}

/**
 * What the readers the signed-in reader follows have been reading, latest first. The API checks who may see what on
 * every read, so it's asked again each time this shows or the window regains focus, and never saved in the browser (see
 * savedQueries).
 */
export function FollowingFeed() {
  const follows = useOwnFollows()
  const feed = useInfiniteQuery({
    queryKey: FEED_KEY,
    queryFn: ({ pageParam }) => apiGet<Feed>(pageParam ? `/feed?before=${pageParam}` : '/feed'),
    initialPageParam: null as string | null,
    getNextPageParam: (last) => last.next,
    staleTime: 0,
    refetchOnWindowFocus: true,
  })

  if (feed.isPending) {
    return (
      <div className="skeleton feed" aria-hidden="true">
        <div className="skeleton-line" />
        <div className="skeleton-line short" />
        <div className="skeleton-line" />
      </div>
    )
  }
  if (feed.isError && !feed.data) {
    return <ErrorNotice error={feed.error} onRetry={() => feed.refetch()} />
  }
  const items = feed.data.pages.flatMap((page) => page.items)
  return (
    <div className="feed">
      {items.length === 0 && !feed.hasNextPage && (
        <p className="muted">
          {follows.data?.followingCount === 0 ? (
            <>
              Follow other readers to see what they’re reading here. Find them by username in{' '}
              <Link to="/search?tab=readers">Search</Link>.
            </>
          ) : (
            'Nothing yet. When the readers you follow start, finish, or review a book, it’ll show up here.'
          )}
        </p>
      )}
      <div className="review-list">
        {items.map((item) => (
          <FeedCard key={item.id} item={item} />
        ))}
      </div>
      {feed.hasNextPage && (
        <button type="button" className="more-button" onClick={() => feed.fetchNextPage()} disabled={feed.isFetchingNextPage}>
          {feed.isFetchingNextPage ? 'Loading…' : 'Load more'}
        </button>
      )}
      {feed.isFetchNextPageError && <ErrorNotice error={feed.error} />}
    </div>
  )
}

function FeedCard({ item: { kind, occurredAt, reader, book, rating, review } }: { item: FeedItem }) {
  return (
    <article className="review-card">
      <Link to={`/books/${book.id}`} tabIndex={-1} aria-hidden="true">
        <Cover url={book.coverUrl} title={book.title} author={book.authors[0]} size="small" />
      </Link>
      <div className="review-card-body">
        <p className="feed-reader">
          <Link to={profilePath(reader.username)} className="reader-row-link">
            <Avatar url={reader.avatarUrl} size="small" />
            <span>@{reader.username}</span>
          </Link>{' '}
          {DID[kind]}
        </p>
        <h2 className="review-card-title">
          <Link to={`/books/${book.id}`}>{book.title}</Link>
        </h2>
        {book.authors.length > 0 && <p className="review-card-byline">{listNames(book.authors)}</p>}
        <p className="review-meta">
          {rating != null && <StarDisplay value={rating} />}
          <span className="mono">{formatLongDate(occurredAt)}</span>
        </p>
        {review && (
          <>
            <ReviewText review={review} hideSpoilers short />
            <ReportReview username={reader.username} book={book} />
          </>
        )}
      </div>
    </article>
  )
}
