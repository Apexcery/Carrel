import { useInfiniteQuery } from '@tanstack/react-query'
import { Link, useParams } from 'react-router'
import { ApiError, apiGet } from '../api'
import { Avatar } from '../components/Avatar'
import { ErrorNotice } from '../components/ErrorNotice'
import { useAnswerFollower, useOwnFollows } from '../follows'
import { usePageTitle } from '../pageTitle'
import { useProfile } from '../profile'
import { profilePath } from '../shelves'
import type { FollowList, ReaderSummary } from '../types'
import { NOT_FOUND_TITLE, NotFoundPage } from './NotFoundPage'

/**
 * A reader's followers, or the readers they follow, at /@username/followers and /@username/following: only the readers
 * the viewer may see, with a line for the rest. On the reader's own followers, each can be removed.
 */
export function FollowListPage({ kind }: { kind: 'followers' | 'following' }) {
  const handle = useParams().handle ?? ''
  const username = handle.startsWith('@') ? handle.slice(1) : ''
  const own = useProfile().data?.username?.toLowerCase() === username.toLowerCase()
  const list = useInfiniteQuery({
    queryKey: ['follow-list', kind, username.toLowerCase()],
    queryFn: ({ pageParam }) =>
      apiGet<FollowList>(`/readers/${encodeURIComponent(username)}/${kind}?offset=${pageParam}`),
    initialPageParam: 0,
    getNextPageParam: (last, pages) => (last.hasMore ? pages.reduce((count, page) => count + page.readers.length, 0) : undefined),
    enabled: username !== '',
  })
  const remove = useAnswerFollower()
  const notFound = !username || (list.error instanceof ApiError && list.error.status === 404)
  const title = kind === 'followers' ? `@${username}’s followers` : `Readers @${username} follows`
  usePageTitle(notFound ? NOT_FOUND_TITLE : title)

  if (notFound) {
    return <NotFoundPage />
  }
  const readers = list.data?.pages.flatMap((page) => page.readers) ?? []
  const hidden = list.data?.pages[0]?.hidden ?? 0

  return (
    <section className="follow-page">
      <p className="mono">
        <Link to={profilePath(username)}>@{username}</Link>
      </p>
      <h1 className="library-title">{kind === 'followers' ? 'Followers' : 'Following'}</h1>
      {list.isPending && <section aria-busy="true" />}
      {list.isError && !list.isFetchNextPageError && <ErrorNotice error={list.error} onRetry={() => list.refetch()} />}
      {list.isSuccess && readers.length === 0 && hidden === 0 && (
        <p className="muted">{kind === 'followers' ? 'No followers yet.' : 'Not following anyone yet.'}</p>
      )}
      <ul className="reader-list">
        {readers.map((reader) => (
          <ReaderRow key={reader.username} reader={reader}>
            {own && kind === 'followers' && (
              <button
                type="button"
                className="link-button"
                disabled={remove.isPending}
                onClick={() => {
                  if (window.confirm(`Remove @${reader.username} from your followers? They won’t be told.`)) {
                    remove.mutate({ username: reader.username, approve: false })
                  }
                }}
              >
                Remove
              </button>
            )}
          </ReaderRow>
        ))}
      </ul>
      {hidden > 0 && (
        <p className="muted">
          {readers.length > 0 ? 'And ' : ''}
          {hidden} {hidden === 1 ? 'reader' : 'readers'} with a private profile.
        </p>
      )}
      {remove.isError && <ErrorNotice error={remove.error} />}
      {list.hasNextPage && (
        <button type="button" className="more-button" onClick={() => list.fetchNextPage()} disabled={list.isFetchingNextPage}>
          {list.isFetchingNextPage ? 'Loading…' : 'Load more'}
        </button>
      )}
      {list.isFetchNextPageError && <ErrorNotice error={list.error} />}
    </section>
  )
}

/** Requests to follow the signed-in reader's private profile, newest first, to approve or decline. */
export function FollowRequestsPage() {
  usePageTitle('Follow requests')
  const follows = useOwnFollows()
  const answer = useAnswerFollower()
  const requests = follows.data?.requests ?? []

  return (
    <section className="follow-page">
      <h1 className="library-title">Follow requests</h1>
      {follows.isPending && <section aria-busy="true" />}
      {follows.isError && <ErrorNotice error={follows.error} onRetry={() => follows.refetch()} />}
      {follows.isSuccess && requests.length === 0 && <p className="muted">No requests waiting.</p>}
      <ul className="reader-list">
        {requests.map((request) => (
          <ReaderRow key={request.username} reader={request}>
            <button
              type="button"
              className="primary-button"
              disabled={answer.isPending}
              onClick={() => answer.mutate({ username: request.username, approve: true })}
            >
              Approve
            </button>
            <button
              type="button"
              className="link-button"
              disabled={answer.isPending}
              onClick={() => answer.mutate({ username: request.username, approve: false })}
            >
              Decline
            </button>
          </ReaderRow>
        ))}
      </ul>
      {answer.isError && <ErrorNotice error={answer.error} />}
    </section>
  )
}

function ReaderRow({ reader, children }: { reader: ReaderSummary; children?: React.ReactNode }) {
  return (
    <li className="reader-row">
      <Link to={profilePath(reader.username)} className="reader-row-link">
        <Avatar url={reader.avatarUrl} size="small" />
        <span>@{reader.username}</span>
      </Link>
      {children && <span className="reader-row-actions">{children}</span>}
    </li>
  )
}
