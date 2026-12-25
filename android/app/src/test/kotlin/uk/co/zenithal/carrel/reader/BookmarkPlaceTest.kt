package uk.co.zenithal.carrel.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BookmarkPlaceTest {
    @Test
    fun showsWholeWordsOnOneLine() {
        assertEquals("Alice opened the door and found…", bookmarkWords("Alice opened\n   the door and found th", "at it led"))
        // Cut between words, so the last is whole.
        assertEquals("Alice opened the door…", bookmarkWords("Alice opened the door", " and found"))
        assertEquals("Alice opened the door…", bookmarkWords("Alice opened the door, ", "and found"))
    }

    @Test
    fun keepsAChaptersLastWordsAsTheyAre() {
        assertEquals("The end.", bookmarkWords("The end.\n", ""))
        assertEquals("The end.", bookmarkWords("The end.", null))
    }

    @Test
    fun hasNoWordsForAPicture() {
        assertNull(bookmarkWords(null, null))
        assertNull(bookmarkWords(" \n", "x"))
    }
}
