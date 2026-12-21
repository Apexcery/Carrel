package uk.co.zenithal.carrel.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryTest {
    private val request = SaveEntryRequest(
        status = ReadingStatus.WantToRead,
        editionId = null,
        rating = 4.5,
        progressUnit = ProgressUnit.Page,
        progressValue = 120.0,
        today = "2026-10-07",
    )

    private fun encode(request: SaveEntryRequest) = CarrelJson.encodeToString(SaveEntryRequest.serializer(), request)

    @Test
    fun `a save without reads leaves the reading history alone`() {
        val json = encode(request)
        assertFalse(json, "\"reads\"" in json)
        assertTrue(json, "\"status\":\"want_to_read\"" in json)
        assertTrue(json, "\"progressUnit\":\"page\"" in json)
        assertTrue(json, "\"today\":\"2026-10-07\"" in json)
    }

    @Test
    fun `removing every read sends an empty history`() {
        val json = encode(request.copy(reads = emptyList()))
        assertTrue(json, "\"reads\":[]" in json)
    }

    @Test
    fun `statuses go by their API names`() {
        assertTrue("\"did_not_finish\"" in encode(request.copy(status = ReadingStatus.DidNotFinish)))
        assertTrue("\"seconds\"" in encode(request.copy(progressUnit = ProgressUnit.Seconds)))
    }

    private val entry = LibraryEntry(
        id = 1, bookId = 7, status = ReadingStatus.Reading, rating = null, editionId = null,
        progressUnit = ProgressUnit.Page, progressValue = 50.0, progressPercent = 25.0, progressTotal = 200,
        addedAt = "2026-09-01T10:00:00Z", updatedAt = "2026-09-01T10:00:00Z",
        reads = listOf(Read(5, "2026-09-01", null, false)),
    )
    private val changedAt = "2026-10-08T12:00:00Z"

    @Test
    fun `finishing offline closes the open read today`() {
        val saved = entry.applied(entry.toRequest().copy(status = ReadingStatus.Read, today = "2026-10-08"), changedAt, 200)
        assertEquals(listOf(Read(5, "2026-09-01", "2026-10-08", false)), saved.reads)
        assertEquals(100.0, saved.progressPercent)
        assertEquals(changedAt, saved.updatedAt)
    }

    @Test
    fun `finishing without an open read adds one finished today`() {
        val wanted = entry.copy(status = ReadingStatus.WantToRead, reads = emptyList())
        val saved = wanted.applied(wanted.toRequest().copy(status = ReadingStatus.Read, today = "2026-10-08"), changedAt, 200)
        assertEquals(listOf(Read(-1, null, "2026-10-08", false)), saved.reads)
    }

    @Test
    fun `starting offline opens a read today, unless one is open`() {
        val wanted = entry.copy(status = ReadingStatus.WantToRead, reads = emptyList())
        assertEquals(listOf(Read(-1, "2026-10-08", null, false)), wanted.applied(wanted.toRequest().copy(status = ReadingStatus.Reading, today = "2026-10-08"), changedAt, 200).reads)
        val paused = entry.copy(status = ReadingStatus.Paused)
        assertEquals(entry.reads, paused.applied(paused.toRequest().copy(status = ReadingStatus.Reading), changedAt, 200).reads)
    }

    @Test
    fun `progress offline works out its percentage`() {
        assertEquals(60.0, entry.applied(entry.toRequest().copy(progressValue = 120.0), changedAt, 200).progressPercent)
        assertEquals(42.0, entry.applied(entry.toRequest().copy(progressUnit = ProgressUnit.Percent, progressValue = 42.0), changedAt, 200).progressPercent)
        assertEquals(33.33, entry.copy(progressUnit = null, progressTotal = null).applied(entry.toRequest().copy(progressValue = 100.0), changedAt, 300).progressPercent)
        assertNull(entry.applied(entry.toRequest().copy(progressUnit = ProgressUnit.Seconds, progressValue = 600.0), changedAt, 200).progressPercent)
    }

    @Test
    fun `reads added offline get made-up ids`() {
        val reads = listOf(ReadInput(5, "2026-09-01", "2026-09-20", false), ReadInput(null, "2026-10-01", null, false))
        val saved = entry.applied(entry.toRequest().copy(reads = reads), changedAt, 200)
        assertEquals(listOf(5L, -1L), saved.reads.map { it.id })
    }

    private val review = Review("Loved it.\nWould read again.", containsSpoilers = false, isPrivate = false, reviewedAt = "2026-09-20T10:00:00Z")

    @Test
    fun `a save without a review doesn't send one, so the API keeps it`() {
        val json = encode(entry.copy(review = review).toRequest().copy(rating = 4.0))
        assertFalse(json, "\"review\"" in json)
    }

    @Test
    fun `removing a review sends empty text`() {
        val json = encode(request.copy(review = ReviewInput("")))
        assertTrue(json, "\"review\":{\"text\":\"\"}" in json)
    }

    @Test
    fun `a review written offline is dated when it was written`() {
        val saved = entry.applied(entry.toRequest().copy(review = ReviewInput("  Loved it.\r\nSo good.  ", isPrivate = true)), changedAt, 200)
        assertEquals(Review("Loved it.\nSo good.", containsSpoilers = false, isPrivate = true, reviewedAt = changedAt), saved.review)
    }

    @Test
    fun `editing a review offline dates the edit, but changing only its ticks doesn't`() {
        val reviewed = entry.copy(review = review)
        val ticked = reviewed.applied(reviewed.toRequest().copy(review = ReviewInput(review.text, containsSpoilers = true)), changedAt, 200)
        assertEquals(review.copy(containsSpoilers = true), ticked.review)
        val edited = reviewed.applied(reviewed.toRequest().copy(review = ReviewInput("Changed my mind.")), changedAt, 200)
        assertEquals(review.copy(text = "Changed my mind.", editedAt = changedAt), edited.review)
    }

    @Test
    fun `other changes offline keep the review, and empty text removes it`() {
        val reviewed = entry.copy(review = review)
        assertEquals(review, reviewed.applied(reviewed.toRequest().copy(rating = 3.0), changedAt, 200).review)
        assertNull(reviewed.applied(reviewed.toRequest().copy(review = ReviewInput(" \n ")), changedAt, 200).review)
    }

    @Test
    fun `entries and saves from before reviews still read`() {
        val saved = """{"status":"reading","editionId":null,"rating":null,"progressUnit":null,"progressValue":null,"today":"2026-10-07"}"""
        assertNull(CarrelJson.decodeFromString(SaveEntryRequest.serializer(), saved).review)
        val old = """{"id":1,"bookId":7,"status":"read","rating":4.0,"editionId":null,"progressUnit":null,"progressValue":null,""" +
            """"progressPercent":100,"progressTotal":null,"addedAt":"2026-09-01T10:00:00Z","updatedAt":"2026-09-01T10:00:00Z","reads":[]}"""
        assertNull(CarrelJson.decodeFromString(LibraryEntry.serializer(), old).review)
    }

    @Test
    fun `reviews list newest first`() {
        val book = LibraryBook(7, null, "A Book", emptyList(), null, null, null, null, null, null)
        val older = LibraryItem(entry.copy(id = 1, review = review), book)
        val newer = LibraryItem(entry.copy(id = 2, review = review.copy(reviewedAt = "2026-10-01T09:00:00+00:00")), book.copy(id = 8))
        val unreviewed = LibraryItem(entry.copy(id = 3), book.copy(id = 9))
        assertEquals(listOf(2L, 1L), reviewedItems(listOf(older, unreviewed, newer)).map { it.first.entry.id })
    }
}
