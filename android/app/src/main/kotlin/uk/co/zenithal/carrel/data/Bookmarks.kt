package uk.co.zenithal.carrel.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import io.ktor.http.HttpMethod
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.time.Instant
import java.util.UUID

/**
 * A page marked in the reader. In a book linked to one in Carrel while signed in, it belongs to that reader's book
 * (`userId` and `bookId`), as Carrel has it on every device, with any change still to send. Otherwise it's only on this
 * phone, in the phone's copy of the book (`phoneBookId`), until that's opened linked and signed in.
 */
@Entity(tableName = "bookmarks")
data class SavedBookmark(
    /** A UUID, made here, so sending it twice doesn't add another. */
    @PrimaryKey val id: String,
    val phoneBookId: Long?,
    val userId: String?,
    val bookId: Long?,
    /** The top of the page as a Readium Locator (JSON), with its chapter's title and first words. */
    val locator: String,
    /** How far through the book, from 0 to 1. */
    val progression: Double,
    val createdAt: String,
    /** What Carrel hasn't been told yet: [ADD] or [REMOVE] (when it no longer shows), or null when it's up to date. */
    val waiting: String? = null,
) {
    companion object {
        const val ADD = "add"
        const val REMOVE = "remove"
    }
}

/** A bookmark as the API has it. */
@Serializable
data class BookmarkDto(val id: String, val locator: String, val progression: Double, val createdAt: String)

@Serializable
data class SaveBookmarkRequest(val locator: String, val progression: Double, val createdAt: String)

@Dao
interface BookmarkDao {
    /** The bookmarks in a phone's copy, and in the Carrel book it's linked to (null when it isn't, or signed out), in book order. */
    @Query(
        "SELECT * FROM bookmarks WHERE (phoneBookId = :phoneBookId OR (userId = :userId AND bookId = :bookId)) " +
            "AND (waiting IS NULL OR waiting != 'remove') ORDER BY progression, createdAt",
    )
    fun observe(phoneBookId: Long, userId: String?, bookId: Long?): Flow<List<SavedBookmark>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun add(bookmarks: List<SavedBookmark>)

    @Query("SELECT * FROM bookmarks WHERE waiting IS NOT NULL AND userId = :userId ORDER BY createdAt")
    suspend fun waiting(userId: String): List<SavedBookmark>

    @Query("UPDATE bookmarks SET waiting = 'remove' WHERE id = :id")
    suspend fun markRemoved(id: String)

    /** It's in Carrel now, unless it's been removed here while it was sent. */
    @Query("UPDATE bookmarks SET waiting = NULL WHERE id = :id AND waiting = 'add'")
    suspend fun markSent(id: String)

    @Query("UPDATE bookmarks SET phoneBookId = NULL, userId = :userId, bookId = :bookId, waiting = 'add' WHERE phoneBookId = :phoneBookId")
    suspend fun moveToCarrel(phoneBookId: Long, userId: String, bookId: Long)

    @Query("DELETE FROM bookmarks WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM bookmarks WHERE phoneBookId = :phoneBookId")
    suspend fun deleteFor(phoneBookId: Long)

    @Query("DELETE FROM bookmarks WHERE userId = :userId AND bookId = :bookId AND waiting IS NULL")
    suspend fun deleteSent(userId: String, bookId: Long)

    /** Puts what Carrel has in place of what it had; changes still waiting stay as they are. */
    @Transaction
    suspend fun replaceSent(userId: String, bookId: Long, bookmarks: List<SavedBookmark>) {
        deleteSent(userId, bookId)
        add(bookmarks)
    }

    @Query("DELETE FROM bookmarks WHERE userId IS NOT NULL")
    suspend fun clear()
}

/**
 * The bookmarks in the books on the phone. Changes are made here first, so they work without a signal, and sent by
 * [SyncWorker] (`schedule`) as soon as there is one.
 */
class Bookmarks(private val dao: BookmarkDao, private val api: ApiClient, private val currentUser: () -> String?, private val schedule: () -> Unit) {
    /** One exchange with Carrel at a time, so a list fetched before a change was sent can't undo it. */
    private val syncing = Mutex()

    fun of(book: PhoneBook): Flow<List<SavedBookmark>> = dao.observe(book.id, currentUser(), book.bookId)

    suspend fun add(book: PhoneBook, locator: String, progression: Double) {
        val userId = currentUser()?.takeIf { book.bookId != null }
        dao.add(
            listOf(
                SavedBookmark(
                    id = UUID.randomUUID().toString(),
                    phoneBookId = book.id.takeIf { userId == null },
                    userId = userId,
                    bookId = book.bookId.takeIf { userId != null },
                    locator = locator,
                    progression = progression.coerceIn(0.0, 1.0),
                    createdAt = Instant.now().toString(),
                    waiting = SavedBookmark.ADD.takeIf { userId != null },
                ),
            ),
        )
        if (userId != null) schedule()
    }

    suspend fun remove(bookmark: SavedBookmark) {
        if (bookmark.userId == null) {
            dao.delete(bookmark.id)
        } else {
            // Even one still waiting to be added, which may be on its way.
            dao.markRemoved(bookmark.id)
            schedule()
        }
    }

    /**
     * As a linked book opens, once it's in the library: moves any bookmarks only on this phone to Carrel, sends what's
     * waiting, and fetches the ones made elsewhere. Without a signal, the ones on the phone are used.
     */
    suspend fun sync(book: PhoneBook) {
        val userId = currentUser() ?: return
        val bookId = book.bookId ?: return
        dao.moveToCarrel(book.id, userId, bookId)
        if (!send()) {
            schedule()
            return
        }
        syncing.withLock {
            val saved = try {
                api.get("/library/books/$bookId/bookmarks", ListSerializer(BookmarkDto.serializer()))
            } catch (_: ApiException) {
                return
            }
            dao.replaceSent(userId, bookId, saved.map { SavedBookmark(it.id, null, userId, bookId, it.locator, it.progression, it.createdAt) })
        }
    }

    /** Sends the waiting changes. False to try again later, without a signal, a session, or a working API. */
    suspend fun send(): Boolean = syncing.withLock {
        val userId = currentUser() ?: return true
        for (bookmark in dao.waiting(userId)) {
            val path = "/library/books/${bookmark.bookId}/bookmarks/${bookmark.id}"
            try {
                if (bookmark.waiting == SavedBookmark.REMOVE) {
                    api.delete(path)
                } else {
                    val request = SaveBookmarkRequest(bookmark.locator, bookmark.progression, bookmark.createdAt)
                    api.send(HttpMethod.Put, path, request, SaveBookmarkRequest.serializer(), BookmarkDto.serializer())
                }
            } catch (e: ApiException) {
                when {
                    e.status !in setOf(400, 404) -> return false
                    // The book isn't in the library yet, or has too many bookmarks: it stays on the phone, and is tried
                    // again the next time.
                    bookmark.waiting == SavedBookmark.ADD -> continue
                    // Otherwise it's gone already, which is what was wanted.
                }
            }
            if (bookmark.waiting == SavedBookmark.REMOVE) dao.delete(bookmark.id) else dao.markSent(bookmark.id)
        }
        true
    }

    /** Makes sure waiting changes will be sent, e.g. after the app was force-stopped, which cancels the work. */
    suspend fun scheduleIfWaiting() {
        if (currentUser()?.let { dao.waiting(it).isNotEmpty() } == true) schedule()
    }

    /** Forgets the bookmarks only on this phone in a book being removed from it. */
    suspend fun forget(book: PhoneBook) = dao.deleteFor(book.id)

    /** Drops the reader's bookmarks from the phone (and any changes waiting), when they sign out or change. */
    suspend fun clear() = dao.clear()

    companion object {
        /** The most bookmarks a book can have, as the API has it (Bookmark.MaxPerBook). */
        const val MOST = 200
    }
}
