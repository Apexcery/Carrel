package uk.co.zenithal.carrel.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import uk.co.zenithal.carrel.reader.readPercent
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class PhoneBooksTest {
    @Test
    fun findsIsbnsAmongTheIdentifiers() {
        val opf = """
            <package unique-identifier="id">
              <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                <dc:identifier id="id">urn:uuid:12345678-1234-1234-1234-123456789012</dc:identifier>
                <dc:identifier opf:scheme="ISBN">978-0-14-143951-8</dc:identifier>
                <dc:identifier>urn:isbn:0141439513</dc:identifier>
                <dc:identifier>isbn:9780141439518</dc:identifier>
                <dc:title>Pride and Prejudice</dc:title>
              </metadata>
            </package>
        """
        assertEquals(listOf("9780141439518", "0141439513"), isbnsInPackage(opf))
    }

    @Test
    fun ignoresIdentifiersThatArentIsbns() {
        val opf = """
            <dc:identifier>urn:uuid:12345678-1234-1234-1234-123456789012</dc:identifier>
            <dc:identifier>https://standardebooks.org/ebooks/jane-austen/pride-and-prejudice</dc:identifier>
            <dc:identifier>9780141439519</dc:identifier>
            <identifier>1234567890123</identifier>
        """
        assertEquals(emptyList<String>(), isbnsInPackage(opf))
    }

    @Test
    fun recognisesAnotherVersionOfTheSameBook() {
        // As Calibre writes a book's package document: its own id, and the book's details.
        val calibre = identityIn(
            """
            <metadata>
              <dc:identifier opf:scheme="calibre" id="calibre_id">258</dc:identifier>
              <dc:identifier opf:scheme="uuid" id="uuid_id">7a1d9a43-5c2e-4f53-9a54-4d3a1c1f6e2b</dc:identifier>
              <dc:title>He Who Fights With Monsters</dc:title>
              <dc:creator opf:role="aut">Shirtaloon</dc:creator>
            </metadata>
            """,
        )
        assertEquals("He Who Fights With Monsters", calibre.title)
        assertEquals("Shirtaloon", calibre.firstAuthor)
        // An updated export keeps Calibre's uuid, whatever else changes.
        assertTrue(sameBook(calibre, BookIdentity(setOf("7a1d9a43-5c2e-4f53-9a54-4d3a1c1f6e2b"), "He Who Fights With Monsters 2", null)))
        // A copy from elsewhere: the same title and first author, ignoring case and punctuation.
        assertTrue(sameBook(calibre, BookIdentity(emptySet(), "He Who Fights with Monsters!", "shirtaloon")))
        assertFalse(sameBook(calibre, BookIdentity(emptySet(), "He Who Fights With Monsters", "Travis Deverell")))
        assertFalse(sameBook(calibre, BookIdentity(emptySet(), "Monsters", "Shirtaloon")))
        // Nothing to go on isn't a match.
        assertFalse(sameBook(BookIdentity(emptySet(), "", null), BookIdentity(emptySet(), "", null)))
    }

    private val chapter = "OPS/chapter 1.xhtml" to "<p>Text</p>"
    private val cover = "OPS/images/the cover.jpg" to "red"
    private val withCover = """
        <package><metadata><dc:title>Dune</dc:title><meta content="c" name="cover"/></metadata>
        <manifest><item id="c" href="images/the%20cover.jpg" media-type="image/jpeg"/></manifest></package>
    """

    /** An EPUB with these files, each dated `time`. */
    private fun epub(opf: String, vararg files: Pair<String, String>, time: Long = 1_600_000_000_000): File {
        val file = File.createTempFile("carrel", ".epub").apply { deleteOnExit() }
        val container = "META-INF/container.xml" to """<container><rootfiles><rootfile full-path="OPS/book.opf"/></rootfiles></container>"""
        ZipOutputStream(file.outputStream()).use { zip ->
            for ((name, text) in listOf(container, "OPS/book.opf" to opf, *files)) {
                zip.putNextEntry(ZipEntry(name).apply { this.time = time })
                zip.write(text.toByteArray())
            }
        }
        return file
    }

    @Test
    fun readsTheSameWhenOnlyItsDetailsChanged() {
        val book = epub(withCover, chapter, cover)
        // Calibre wrote it out again, in another order.
        assertTrue(sameText(book, epub(withCover, cover, chapter, time = 1_700_000_000_000)))
        // Its details, its cover, and Calibre's bookmarks.
        assertTrue(sameText(book, epub(withCover.replace("Dune", "Dune (Book 1)"), chapter, cover)))
        assertTrue(sameText(book, epub(withCover, chapter, cover.first to "blue")))
        assertTrue(sameText(book, epub(withCover, chapter, cover, "META-INF/calibre_bookmarks.txt" to "page 3")))
        // A cover where it had none.
        assertTrue(sameText(epub("<package/>", chapter), book))
    }

    @Test
    fun readsDifferentlyWhenItsTextOrPicturesChanged() {
        val book = epub(withCover, chapter, cover)
        assertFalse(sameText(book, epub(withCover, chapter.first to "<p>Next</p>", cover)))
        assertFalse(sameText(book, epub(withCover, chapter, cover, "OPS/chapter 2.xhtml" to "<p>More</p>")))
        assertFalse(sameText(book, epub(withCover, cover)))
        assertFalse(sameText(book, epub(withCover, chapter, cover, "OPS/images/map.jpg" to "map")))
        // A file that can't be read isn't taken for the same.
        val broken = File.createTempFile("carrel", ".epub").apply { deleteOnExit(); writeText("not a zip") }
        assertFalse(sameText(book, broken))
        assertFalse(sameText(broken, broken))
    }

    @Test
    fun findsTheCoverPicture() {
        assertEquals("OPS/images/the cover.jpg", coverPath(withCover, "OPS/book.opf"))
        val epub3 = """<opf:item properties="svg cover-image" media-type='image/png' href='../c.png' id='x'/>"""
        assertEquals("c.png", coverPath(epub3, "OPS/book.opf"))
        // Some books name a page as their cover, which is part of what's read.
        assertNull(coverPath("""<meta name="cover" content="p"/><item id="p" href="p.xhtml" media-type="application/xhtml+xml"/>""", "book.opf"))
        assertNull(coverPath("<package/>", "book.opf"))
    }

    @Test
    fun movesTheStyleOnAChaptersHtmlTagIntoItsHead() {
        // As Calibre writes some chapters.
        val chapter = """
            <html xmlns="http://www.w3.org/1999/xhtml" style="font-size:1.205rem;">
            <head>
              <title>Chosen</title>
            </head>
            <body class="calibre"><p style="color: red">Text</p></body>
            </html>
        """
        val moved = """
            <html xmlns="http://www.w3.org/1999/xhtml">
            <head>
              <title>Chosen</title>
            <style>:root { font-size:1.205rem; }</style></head>
            <body class="calibre"><p style="color: red">Text</p></body>
            </html>
        """
        assertEquals(moved, htmlStyleInHead(chapter))
        assertEquals(
            "<html lang='en'><head><style>:root { margin: 0 }</style></head></html>",
            htmlStyleInHead("<html style='margin: 0' lang='en'><head></head></html>"),
        )
        // Chapters without one stay as they are.
        val plain = "<html xmlns=\"http://www.w3.org/1999/xhtml\" xml:lang=\"en\"><head></head><body style=\"margin: 0\"></body></html>"
        assertEquals(plain, htmlStyleInHead(plain))
    }

    @Test
    fun readsWholePercentages() {
        assertEquals(0, readPercent(0.0))
        assertEquals(43, readPercent(0.4321))
        assertEquals(100, readPercent(0.996))
        assertEquals(100, readPercent(1.2))
    }

    private fun save(status: ReadingStatus, today: String, progress: Double? = null, reads: List<ReadInput>? = null) =
        SaveEntryRequest(status, null, null, progress?.let { ProgressUnit.Percent }, progress, today, reads)

    @Test
    fun aLaterSaveReplacesAnEarlierOneLikeIt() {
        val earlier = save(ReadingStatus.Reading, "2026-10-08", 10.0)
        val later = save(ReadingStatus.Reading, "2026-10-09", 15.0)
        // The earlier date stays, for the read dates a status change sets.
        assertEquals(later.copy(today = "2026-10-08"), replacing(earlier, later))
    }

    @Test
    fun keepsSavesThatChangeTheStatusOrHistory() {
        assertNull(replacing(save(ReadingStatus.WantToRead, "2026-10-08"), save(ReadingStatus.Reading, "2026-10-08", 5.0)))
        val history = listOf(ReadInput(null, "2026-10-01", null, false))
        assertNull(replacing(save(ReadingStatus.Reading, "2026-10-08", reads = history), save(ReadingStatus.Reading, "2026-10-08", 5.0)))
        assertNull(replacing(save(ReadingStatus.Reading, "2026-10-08", 5.0), save(ReadingStatus.Reading, "2026-10-08", reads = history)))
    }

    @Test
    fun keepsAWaitingReviewWhenALaterSaveLeavesItAlone() {
        val reviewed = save(ReadingStatus.Read, "2026-10-08").copy(review = ReviewInput("Loved it."))
        val rated = save(ReadingStatus.Read, "2026-10-09").copy(rating = 4.0)
        assertEquals(rated.copy(today = "2026-10-08", review = ReviewInput("Loved it.")), replacing(reviewed, rated))
        assertEquals(reviewed.copy(today = "2026-10-09"), replacing(rated, reviewed))
    }

    @Test
    fun keepsBothOfTwoReviewChanges() {
        // Each one's dates depend on the review before it, so both go.
        val first = save(ReadingStatus.Read, "2026-10-08").copy(review = ReviewInput("Loved it."))
        val second = save(ReadingStatus.Read, "2026-10-08").copy(review = ReviewInput("Loved it, mostly."))
        assertNull(replacing(first, second))
    }
}
