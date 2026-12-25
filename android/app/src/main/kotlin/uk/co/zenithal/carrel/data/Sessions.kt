package uk.co.zenithal.carrel.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import io.ktor.http.HttpMethod
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import java.time.Instant

/** Coming back sooner than this after the clock stopped carries on the same reading session. */
const val SESSION_BREAK_MS = 15 * 60_000L

/** Reading sessions shorter than this are opening a book to check something, so they're never sent. */
const val SHORTEST_SESSION_MS = 60_000L

/** A sitting with a book in the eReader, kept on the phone as it goes, until Carrel has it. Times are in milliseconds. */
@Entity(tableName = "sessions")
data class SavedSession(
    /** Made on the phone, so sending it again doesn't count it twice. */
    @PrimaryKey val id: String,
    /** Whose it is, so it's never sent as anyone else's. */
    val userId: String,
    val bookId: Long,
    val startedAt: Long,
    /** The date it started here (yyyy-MM-dd), as reading dates go by. */
    val startedOn: String,
    /** When the clock last ran. */
    val lastReadAt: Long,
    /** Time read, without the pauses. */
    val readMs: Long,
    val startProgression: Double,
    val endProgression: Double,
    /** How much of the time read Carrel has. */
    val sentMs: Long = 0,
)

/** What's worth sending of these sessions: those long enough, with time Carrel doesn't have. */
internal fun sessionsToSend(sessions: List<SavedSession>) = sessions.filter { it.readMs >= SHORTEST_SESSION_MS && it.readMs > it.sentMs }

/** Those done with: too long ago to carry on, and either sent or too short to be. */
internal fun sessionsDoneWith(sessions: List<SavedSession>, now: Long) =
    (sessions - sessionsToSend(sessions).toSet()).filter { now - it.lastReadAt > SESSION_BREAK_MS }

@Dao
interface SavedSessionDao {
    @Query("SELECT * FROM sessions ORDER BY startedAt")
    suspend fun all(): List<SavedSession>

    @Query("SELECT * FROM sessions WHERE id = :id")
    suspend fun get(id: String): SavedSession?

    @Upsert
    suspend fun save(session: SavedSession)

    @Query("UPDATE sessions SET sentMs = :sentMs WHERE id = :id")
    suspend fun sent(id: String, sentMs: Long)

    @Query("DELETE FROM sessions WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM sessions")
    suspend fun clear()
}

/** Reading that may not have been sent yet, so like changes.db, a new version of this needs a real migration. */
@Database(entities = [SavedSession::class], version = 1, exportSchema = false)
abstract class SessionsDatabase : RoomDatabase() {
    abstract fun sessions(): SavedSessionDao

    companion object {
        fun create(context: Context): SessionsDatabase = Room.databaseBuilder(context, SessionsDatabase::class.java, "sessions.db").build()
    }
}

@Serializable
data class SaveSessionRequest(
    val startedAt: String,
    val startedOn: String,
    val lastReadAt: String,
    val seconds: Long,
    val startProgression: Double,
    val endProgression: Double,
)

/** Reading sessions on this phone, sent by [SyncWorker] once there's a signal. */
class Sessions(private val dao: SavedSessionDao, private val currentUser: () -> String?) {
    /** One change at a time, in order. */
    private val lock = Mutex()

    /** The book's session to carry on with, after a short break. */
    suspend fun recent(userId: String, bookId: Long, now: Long): SavedSession? = lock.withLock {
        dao.all().lastOrNull { it.userId == userId && it.bookId == bookId && now - it.lastReadAt <= SESSION_BREAK_MS }
    }

    suspend fun save(session: SavedSession) = lock.withLock {
        // It may have been sent since the clock last heard.
        dao.save(session.copy(sentMs = dao.get(session.id)?.sentMs ?: 0))
    }

    suspend fun areWaiting() = sessionsToSend(dao.all()).isNotEmpty()

    suspend fun clear() = lock.withLock { dao.clear() }

    /** Sends the sessions waiting. True when they've all gone (or been dropped); false to try again later. */
    suspend fun send(api: ApiClient): Boolean {
        val userId = currentUser() ?: return false
        dao.all().filter { it.userId != userId }.forEach { dao.delete(it.id) }
        for (session in sessionsToSend(dao.all())) {
            try {
                api.send(
                    HttpMethod.Put,
                    "/library/books/${session.bookId}/sessions/${session.id}",
                    SaveSessionRequest(
                        startedAt = Instant.ofEpochMilli(session.startedAt).toString(),
                        startedOn = session.startedOn,
                        lastReadAt = Instant.ofEpochMilli(session.lastReadAt).toString(),
                        seconds = session.readMs / 1000,
                        startProgression = session.startProgression.coerceIn(0.0, 1.0),
                        endProgression = session.endProgression.coerceIn(0.0, 1.0),
                    ),
                    SaveSessionRequest.serializer(),
                )
                // It may have gone on since: what's been read after this goes next time.
                dao.sent(session.id, session.readMs)
            } catch (e: ApiException) {
                // Turned away for good: sessions are turned off (409), or the book's gone from the library (404).
                if (e.status !in setOf(400, 404, 409)) return false
                dao.delete(session.id)
            }
        }
        sessionsDoneWith(dao.all(), System.currentTimeMillis()).forEach { dao.delete(it.id) }
        return true
    }
}
