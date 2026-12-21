import { Link } from 'react-router'
import { useSession } from '../auth'
import { useFollow } from '../follows'
import { profilePath } from '../shelves'
import { signInPath } from '../signIn'
import type { FollowState } from '../types'
import { ErrorNotice } from './ErrorNotice'

/**
 * Follow, Request to follow (a private profile), Requested, or Following; the last two undo it. Signed-out visitors get
 * a link to sign in. Leaving a private profile asks first, since following again means asking again.
 */
export function FollowButton({ username, follow, isPublic }: { username: string; follow: FollowState | null; isPublic: boolean }) {
  const signedIn = Boolean(useSession())
  const mutation = useFollow(username)
  if (!signedIn) {
    return (
      <Link to={signInPath()} className="primary-button">
        Follow
      </Link>
    )
  }
  if (follow === null) {
    return null
  }

  const following = follow !== 'none'
  function toggle() {
    if (follow === 'following' && !isPublic && !window.confirm(`Unfollow @${username}? Their profile is private, so you’d need to ask again to see it.`)) {
      return
    }
    mutation.mutate(!following)
  }

  return (
    <div className="follow-action">
      <button
        type="button"
        className={following ? 'secondary-button' : 'primary-button'}
        disabled={mutation.isPending}
        onClick={toggle}
        aria-label={follow === 'requested' ? 'Requested: withdraw your request' : follow === 'following' ? 'Following: unfollow' : undefined}
      >
        {follow === 'following' ? 'Following' : follow === 'requested' ? 'Requested' : isPublic ? 'Follow' : 'Request to follow'}
      </button>
      {mutation.isError && <ErrorNotice error={mutation.error} />}
    </div>
  )
}

/** "12 following · 8 followers", each opening its list. */
export function FollowCounts({ username, following, followers }: { username: string; following: number; followers: number }) {
  return (
    <p className="follow-counts mono">
      <Link to={`${profilePath(username)}/following`}>{following} following</Link>
      {' · '}
      <Link to={`${profilePath(username)}/followers`}>
        {followers} {followers === 1 ? 'follower' : 'followers'}
      </Link>
    </p>
  )
}
