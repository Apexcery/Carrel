import { useQuery } from '@tanstack/react-query'
import { ApiError, apiGet } from './api'
import { useCustomShelves } from './customShelves'
import { useOwnFollows } from './follows'
import { useProfile } from './profile'
import type { LibraryItem, Reader } from './types'

/**
 * The reader whose profile is at /@username, with their library. The signed-in reader's own comes from their library,
 * shelves, profile, and follows, so it keeps up with their changes; anyone else's from /readers. Not found covers a
 * private profile the viewer can't see too; `restricted` is that profile's username and follow state, for the profile
 * page's request to follow.
 */
export function useReader(username: string) {
  const profile = useProfile().data
  const isOwn = profile?.username?.toLowerCase() === username.toLowerCase()
  const library = useQuery({ queryKey: ['library'], queryFn: () => apiGet<LibraryItem[]>('/library'), enabled: isOwn })
  const shelves = useCustomShelves(isOwn)
  const follows = useOwnFollows()
  const other = useQuery({
    queryKey: ['readers', username.toLowerCase()],
    // An API from before custom shelves sends none.
    queryFn: async () => {
      const reader = await apiGet<Reader>(`/readers/${encodeURIComponent(username)}`)
      return { ...reader, shelves: reader.shelves ?? [] }
    },
    enabled: !isOwn && username !== '',
  })
  const query = isOwn ? library : other
  const restricted = !isOwn && other.data?.restricted ? other.data : undefined
  const reader: Reader | undefined = isOwn
    ? library.data &&
      shelves.data &&
      follows.data &&
      profile && {
        username: profile.username!,
        isPublic: profile.isPublic,
        avatarUrl: profile.avatarUrl,
        goals: profile.goals,
        library: library.data,
        shelves: shelves.data,
        followingCount: follows.data.followingCount,
        followersCount: follows.data.followersCount,
        follow: null,
        restricted: false,
      }
    : restricted
      ? undefined
      : other.data
  return {
    reader,
    isOwn,
    restricted,
    notFound: (query.error instanceof ApiError && query.error.status === 404) || restricted !== undefined,
    error: query.error ?? (isOwn ? (shelves.error ?? follows.error) : null),
    refetch: () => {
      if (isOwn) {
        shelves.refetch()
        follows.refetch()
      }
      return query.refetch()
    },
  }
}
