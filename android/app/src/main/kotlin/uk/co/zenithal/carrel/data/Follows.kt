package uk.co.zenithal.carrel.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Where the signed-in reader stands with another. Requested is a request to follow a private profile. */
@Serializable
enum class FollowState {
    @SerialName("none") None,
    @SerialName("requested") Requested,
    @SerialName("following") Following,
}

/** A reader in a follower list or the requests list. */
@Serializable
data class ReaderSummary(val username: String, val avatarUrl: String?)

/** A page of a follower or following list, and how many in the whole list have profiles the reader can't see. */
@Serializable
data class FollowList(val readers: List<ReaderSummary>, val hasMore: Boolean, val hidden: Int)

@Serializable
data class FollowRequest(val username: String, val avatarUrl: String?, val requestedAt: String)

/** The signed-in reader's follow counts, and the requests to follow them, newest first (GET /profile/follows). */
@Serializable
data class OwnFollows(val followingCount: Int, val followersCount: Int, val requests: List<FollowRequest>)

const val OWN_FOLLOWS_PATH = "/profile/follows"

enum class FollowListKind(val path: String, val title: String) {
    Followers("followers", "Followers"),
    Following("following", "Following"),
}

/** What a followed reader did with a book, worded to go between their username and its title. */
@Serializable
enum class ActivityKind(val did: String) {
    @SerialName("started") Started("started reading"),
    @SerialName("finished") Finished("finished"),
    @SerialName("did_not_finish") DidNotFinish("didn’t finish"),
    @SerialName("reviewed") Reviewed("reviewed"),
}

/** Something a reader the signed-in reader follows did: `rating` for a book finished or reviewed, `review` for a review. */
@Serializable
data class FeedItem(
    val id: Long,
    val kind: ActivityKind,
    val occurredAt: String,
    val reader: ReaderSummary,
    val book: LibraryBook,
    val rating: Double?,
    val review: Review?,
)

/** A page of the feed (GET /feed), latest first. `next` asks for the page after it, and is null on the last. */
@Serializable
data class Feed(val items: List<FeedItem>, val next: String?)

/**
 * Following and unfollowing, and answering requests; each then saves fresh copies of what it changed, so the
 * profile, the lists, and the You tab's badge show it at once.
 */
class FollowChanges(private val api: ApiClient, private val store: Store) {

    /** Follows a reader (or asks to, for a private profile), or unfollows them (or withdraws the request). */
    suspend fun follow(username: String, follow: Boolean) {
        val path = "/readers/$username/follow"
        if (follow) api.post(path) else api.delete(path)
        refresh("/readers/$username", Reader.serializer())
        refresh(OWN_FOLLOWS_PATH, OwnFollows.serializer())
    }

    /** Approves a request to follow the signed-in reader. */
    suspend fun approve(username: String) {
        api.post("/profile/follow-requests/$username")
        refresh(OWN_FOLLOWS_PATH, OwnFollows.serializer())
    }

    /** Declines a request, or removes a follower. They aren't told. */
    suspend fun remove(username: String) {
        api.delete("/profile/followers/$username")
        refresh(OWN_FOLLOWS_PATH, OwnFollows.serializer())
    }

    private suspend fun <T> refresh(path: String, serializer: kotlinx.serialization.KSerializer<T>) =
        store.save(path, api.get(path, serializer), serializer)
}
