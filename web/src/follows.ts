import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { apiGet, apiSend } from './api'
import { useSession } from './auth'
import type { FollowResult, OwnFollows } from './types'

export const OWN_FOLLOWS_KEY = ['follows']
export const FEED_KEY = ['feed']

/**
 * The signed-in reader's follow counts and the requests waiting for them, for the header's badge and their own profile.
 * Checked again when the window regains focus, so new requests show up without reloading.
 */
export function useOwnFollows() {
  const signedIn = Boolean(useSession())
  return useQuery({
    queryKey: OWN_FOLLOWS_KEY,
    queryFn: () => apiGet<OwnFollows>('/profile/follows'),
    enabled: signedIn,
    staleTime: 60 * 1000,
    refetchOnWindowFocus: true,
  })
}

/** Follows a reader (or asks to, for a private profile), or unfollows them (or withdraws the request). */
export function useFollow(username: string) {
  const queryClient = useQueryClient()
  const path = `/readers/${encodeURIComponent(username)}/follow`
  return useMutation({
    mutationFn: (follow: boolean) => (follow ? apiSend<FollowResult>('POST', path) : apiSend<null>('DELETE', path)),
    onSettled: () => {
      // Dropped rather than refreshed, so someone just unfollowed doesn't show for a moment.
      queryClient.removeQueries({ queryKey: FEED_KEY })
      void queryClient.invalidateQueries({ queryKey: ['readers', username.toLowerCase()] })
      void queryClient.invalidateQueries({ queryKey: OWN_FOLLOWS_KEY })
      void queryClient.invalidateQueries({ queryKey: ['follow-list'] })
    },
  })
}

/** Approves a request to follow the signed-in reader, declines one, or removes a follower. */
export function useAnswerFollower() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: ({ username, approve }: { username: string; approve: boolean }) =>
      approve
        ? apiSend<void>('POST', `/profile/follow-requests/${encodeURIComponent(username)}`)
        : apiSend<void>('DELETE', `/profile/followers/${encodeURIComponent(username)}`),
    onSettled: () => {
      void queryClient.invalidateQueries({ queryKey: OWN_FOLLOWS_KEY })
      void queryClient.invalidateQueries({ queryKey: ['follow-list'] })
    },
  })
}
