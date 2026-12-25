package uk.co.zenithal.carrel.data

import io.ktor.http.HttpMethod
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer

/** The signed-in reader's profile (GET /profile). */
@Serializable
data class Profile(
    /** Null until the reader chooses one. */
    val username: String?,
    /** Whether anyone can see the reader's profile and library; if not, only they can. */
    val isPublic: Boolean,
    /** Null without a picture. */
    val avatarUrl: String?,
    /** Every year's goal the reader has set, oldest first. */
    val goals: List<ReadingGoal>,
    /** Whether time spent in the eReader is recorded. The default is for a copy saved before this came. */
    val recordsSessions: Boolean = true,
)

@Serializable
data class ReadingGoal(val year: Int, val books: Int)

/**
 * Any reader's profile, with their whole library and public custom shelves (GET /readers/{username}), when it's public
 * or the reader is an approved follower. Restricted is a private one shown to someone else: only the username and
 * follow state, so they can ask to follow. Signed out, a private one is not found.
 */
@Serializable
data class Reader(
    val username: String,
    val isPublic: Boolean,
    val avatarUrl: String?,
    val goals: List<ReadingGoal>,
    val library: List<LibraryItem>,
    // Defaults, so a copy saved before shelves, or follows, came still reads.
    val shelves: List<CustomShelf> = emptyList(),
    val followingCount: Int = 0,
    val followersCount: Int = 0,
    /** Null signed out, and on the reader's own profile. */
    val follow: FollowState? = null,
    val restricted: Boolean = false,
)

@Serializable
data class UsernameAvailability(val available: Boolean, val reason: String?)

@Serializable
data class SaveProfileRequest(val username: String, val isPublic: Boolean? = null, val recordsSessions: Boolean? = null)

@Serializable
data class SaveGoalRequest(val books: Int)

/** The reader's password, which the API checks before deleting their library or account. */
@Serializable
data class PasswordConfirmation(val password: String)

const val PROFILE_PATH = "/profile"

/** 3 to 20 letters, numbers, underscores, or hyphens, as the API checks. */
val VALID_USERNAME = Regex("^[A-Za-z0-9_-]{3,20}$")

private val GOALS = ListSerializer(ReadingGoal.serializer())

/** Sets or removes a year's reading goal, then puts the reader's goals into the saved profile, so they show at once. */
class GoalChanges(private val api: ApiClient, private val store: Store) {

    suspend fun save(year: Int, books: Int) =
        saved(api.send(HttpMethod.Put, "/profile/goals/$year", SaveGoalRequest(books), SaveGoalRequest.serializer(), GOALS))

    suspend fun remove(year: Int) = saved(api.delete("/profile/goals/$year", GOALS))

    private suspend fun saved(goals: List<ReadingGoal>) =
        store.update(PROFILE_PATH, Profile.serializer()) { it.copy(goals = goals) }
}
