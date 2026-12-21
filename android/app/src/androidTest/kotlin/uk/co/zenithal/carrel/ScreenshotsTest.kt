package uk.co.zenithal.carrel

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.core.content.edit
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.services.storage.TestStorage
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.user.UserInfo
import io.github.jan.supabase.auth.user.UserSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import uk.co.zenithal.carrel.auth.Session
import uk.co.zenithal.carrel.data.PhoneBook
import uk.co.zenithal.carrel.data.reviewYear
import uk.co.zenithal.carrel.reader.openReader
import uk.co.zenithal.carrel.ui.theme.ThemeChoice
import java.io.File
import java.time.LocalDate
import kotlin.math.roundToInt

/**
 * Takes the screenshots on the website's /android page, in both themes, into TestStorage (`updateScreenshots` copies
 * them to web/public/android-screens). The app talks to a mock API on the device, at the debug build's own address,
 * which answers with web/screenshots/fixtures.ts's responses and pictures, and the reader is signed in with a made-up
 * session that's never refreshed, so nothing reaches the real API or Supabase.
 */
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 30)
class ScreenshotsTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = ApplicationProvider.getApplicationContext<CarrelApp>()
    private val container get() = app.container
    private val testAssets = instrumentation.context.assets
    private val fixtures: JsonObject = Json.parseToJsonElement(testAssets.open("api.json").reader().readText()).jsonObject

    /** When the app last asked the mock API for anything, to tell when a screen has finished loading. */
    @Volatile private var lastRequest = SystemClock.uptimeMillis()

    private val server = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                lastRequest = SystemClock.uptimeMillis()
                val path = request.url.encodedPath
                val json = fixtures[path]
                return when {
                    request.method == "GET" && json != null ->
                        MockResponse.Builder().addHeader("Content-Type", "application/json").body(json.toString()).build()
                    request.method == "GET" && path.startsWith("/images/") ->
                        MockResponse.Builder().addHeader("Content-Type", "image/jpeg")
                            .body(Buffer().write(testAssets.open(path.removePrefix("/images/")).readBytes())).build()
                    else -> MockResponse.Builder().code(404).build()
                }
            }
        }
    }

    // The device's own settings, put back afterwards.
    private var nightMode = ""
    private var immersiveConfirmations = ""

    @Before
    fun setUp() {
        server.start(API_PORT)
        signIn()
        // The reader's footer leaves out the time, which would change the shots on every run.
        app.getSharedPreferences("reader", Context.MODE_PRIVATE).edit {
            putString("footerClockControlsPlace", "Off")
            putString("footerClockAlwaysPlace", "Off")
        }
        // Without Year in Review's banner, which shows from 25 December to 7 January.
        reviewYear(LocalDate.now())?.let { year -> app.getSharedPreferences("year-review", Context.MODE_PRIVATE).edit { putInt("dismissed", year) } }
        nightMode = shell("cmd uimode night").substringAfter("Night mode: ").trim()
        // Without the first-time "Viewing full screen" notice over the reader.
        immersiveConfirmations = shell("settings get secure immersive_mode_confirmations").trim()
        shell("settings put secure immersive_mode_confirmations confirmed")
    }

    @After
    fun tearDown() {
        shell("wm size reset")
        shell("wm density reset")
        shell("am broadcast -a com.android.systemui.demo -e command exit")
        if (nightMode.isNotEmpty()) shell("cmd uimode night $nightMode")
        if (immersiveConfirmations == "null") shell("settings delete secure immersive_mode_confirmations")
        else shell("settings put secure immersive_mode_confirmations $immersiveConfirmations")
        server.close()
    }

    @Test
    fun takeScreenshots() {
        for (theme in listOf(ThemeChoice.Light, ThemeChoice.Dark)) {
            val suffix = theme.name.lowercase()
            container.appearance.setTheme(theme)
            shell("cmd uimode night ${if (theme == ThemeChoice.Dark) "yes" else "no"}")
            screenSize(PHONE_SIZE, PHONE_DENSITY)

            shoot("home-$suffix", Intent(app, MainActivity::class.java))
            shoot("book-$suffix", link("/books/7")) { scroll(560) }
            shoot("author-$suffix", link("/authors/hardcover/9001"))
            shoot("library-$suffix", Intent(Intent.ACTION_VIEW, null, app, MainActivity::class.java).putExtra(SHORTCUT_TAB, "library")) {
                scroll(1400)
                scroll(1400)
                scroll(700)
            }
            shoot("finished-$suffix", Intent(app, MainActivity::class.java).putExtra(MainActivity.FINISHED_BOOK, 1L))
            read("reader-$suffix", PHONE_SCALE)
            screenSize(UNFOLDED_SIZE, UNFOLDED_DENSITY)
            read("spread-$suffix", UNFOLDED_SCALE, controls = false)
        }
    }

    /**
     * Sets the screen to `size` (as 1080x2400) and `density`, whatever the device's own, so the shots come out the
     * same on any emulator. That restarts the status bar, which leaves demo mode, so it's entered again.
     */
    private fun screenSize(size: String, density: Int) {
        shell("wm size $size")
        shell("wm density $density")
        Thread.sleep(SYSTEM_UI_RESTART_MS)
        demoMode()
    }

    /** Opens a screen, does `then` (e.g. scrolls), and takes its picture once everything on it has loaded. */
    private fun shoot(name: String, intent: Intent, then: () -> Unit = {}) {
        ActivityScenario.launch<MainActivity>(intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NEW_TASK)).use {
            settle()
            then()
            settle()
            capture(name, PHONE_SCALE)
        }
    }

    /**
     * Opens A Study in Scarlet in the reader at chapter II, from a fresh copy, and takes its picture, with the controls
     * showing if `controls` is true (the reader opens without them).
     */
    private fun read(name: String, scale: Float, controls: Boolean = true) {
        val book = addBookAtChapterTwo()
        ActivityScenario.launch<MainActivity>(Intent(app, MainActivity::class.java)).use { scenario ->
            settle()
            var activity: Activity? = null
            scenario.onActivity { activity = it }
            runBlocking { withContext(Dispatchers.Main) { openReader(activity!!, container, book) } }
            // The book lays out in a WebView, which asks the mock API for nothing.
            Thread.sleep(READER_LAYOUT_MS)
            if (controls) {
                val (width, height) = shell("wm size").substringAfterLast(": ").trim().split("x").map(String::toInt)
                shell("input tap ${width / 2} ${height / 2}")
            }
            settle()
            capture(name, scale)
            shell("input keyevent KEYCODE_BACK")
            settle()
        }
        runBlocking { container.phoneBooks.remove(book) }
    }

    private fun addBookAtChapterTwo(): PhoneBook = runBlocking {
        val file = File(app.cacheDir, "a-study-in-scarlet.epub")
        testAssets.open("a-study-in-scarlet.epub").use { input -> file.outputStream().use(input::copyTo) }
        val book = container.phoneBooks.add(Uri.fromFile(file))
        val publication = container.phoneBooks.open(book)
        val chapter = publication.readingOrder.first { it.href.toString().contains(CHAPTER_TWO) }
        val locator = publication.locatorFromLink(chapter)!!
        publication.close()
        container.phoneBooks.savePosition(book.id, locator.toJSON().toString(), locator.locations.totalProgression)
        container.phoneBooks.get(book.id)!!
    }

    /** Signs in as the fixtures' reader with a session that never expires, so it's never refreshed with Supabase. */
    private fun signIn() = runBlocking {
        val user = UserInfo(aud = "authenticated", id = READER_ID, email = "eleanor@example.com")
        container.supabase.auth.importSession(
            UserSession(accessToken = "screenshots", refreshToken = "screenshots", expiresIn = TEN_YEARS_S, tokenType = "bearer", user = user),
            autoRefresh = false,
        )
        withTimeout(30_000) { container.session.state.first { it is Session.SignedIn } }
    }

    /** A link to one of the local website's pages, which debug builds open as the app's own. */
    private fun link(path: String) = Intent(Intent.ACTION_VIEW, Uri.parse("http://localhost:5173$path"), app, MainActivity::class.java)

    /**
     * Drags the screen up by `px` in even steps, then holds still before letting go, so it doesn't fling on and lands
     * in the same place every run.
     */
    private fun scroll(px: Int) {
        val down = SystemClock.uptimeMillis()
        touch(down, MotionEvent.ACTION_DOWN, SCROLL_FROM_Y)
        for (step in 1..SCROLL_STEPS) {
            Thread.sleep(FRAME_MS)
            touch(down, MotionEvent.ACTION_MOVE, SCROLL_FROM_Y - px * step / SCROLL_STEPS)
        }
        repeat(SCROLL_STEPS) {
            Thread.sleep(FRAME_MS)
            touch(down, MotionEvent.ACTION_MOVE, SCROLL_FROM_Y - px)
        }
        touch(down, MotionEvent.ACTION_UP, SCROLL_FROM_Y - px)
    }

    private fun touch(downTime: Long, action: Int, y: Int) {
        val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, SCROLL_X, y.toFloat(), 0)
        event.source = InputDevice.SOURCE_TOUCHSCREEN
        instrumentation.uiAutomation.injectInputEvent(event, true)
        event.recycle()
    }

    /** Waits until the app has asked the mock API for nothing for `quietMs` (pages and covers have loaded), and animations end. */
    private fun settle(quietMs: Long = 1_500) {
        val start = SystemClock.uptimeMillis()
        while (SystemClock.uptimeMillis() - lastRequest < quietMs && SystemClock.uptimeMillis() - start < 30_000) Thread.sleep(100)
        instrumentation.waitForIdleSync()
        Thread.sleep(1_000)
    }

    /**
     * Takes the screen's picture once two in a row come out the same, so nothing is caught part way through moving (a
     * sheet opening, the navigation bar's Assistant ring).
     */
    private fun capture(name: String, scale: Float) {
        val start = SystemClock.uptimeMillis()
        var screen = instrumentation.uiAutomation.takeScreenshot()
        while (SystemClock.uptimeMillis() - start < STILL_TIMEOUT_MS) {
            Thread.sleep(STILL_INTERVAL_MS)
            val next = instrumentation.uiAutomation.takeScreenshot()
            val still = next.sameAs(screen)
            screen = next
            if (still) break
        }
        val scaled = Bitmap.createScaledBitmap(screen, (screen.width * scale).roundToInt(), (screen.height * scale).roundToInt(), true)
        TestStorage().openOutputFile("$name.webp").use { scaled.compress(Bitmap.CompressFormat.WEBP_LOSSY, WEBP_QUALITY, it) }
    }

    /** A clean status bar: 9:30, full signal and battery, no notifications. */
    private fun demoMode() {
        shell("settings put global sysui_demo_allowed 1")
        shell("am broadcast -a com.android.systemui.demo -e command enter")
        shell("am broadcast -a com.android.systemui.demo -e command clock -e hhmm 0930")
        shell("am broadcast -a com.android.systemui.demo -e command battery -e level 100 -e plugged false")
        shell("am broadcast -a com.android.systemui.demo -e command network -e wifi show -e level 4")
        shell("am broadcast -a com.android.systemui.demo -e command network -e mobile show -e datatype none -e level 4")
        shell("am broadcast -a com.android.systemui.demo -e command notifications -e visible false")
    }

    /** Runs a shell command on the device and returns its output, once it has finished. */
    private fun shell(command: String): String =
        instrumentation.uiAutomation.executeShellCommand(command).use { fd ->
            android.os.ParcelFileDescriptor.AutoCloseInputStream(fd).reader().readText()
        }

    private companion object {
        /** The debug build's API address, localhost:5155, which the mock API takes the place of. */
        const val API_PORT = 5155
        const val SHORTCUT_TAB = "uk.co.zenithal.carrel.TAB"
        const val READER_ID = "00000000-0000-4000-8000-000000000001"
        const val TEN_YEARS_S = 10L * 365 * 24 * 60 * 60
        /** Chapter II, The Science of Deduction, in Project Gutenberg's EPUB. */
        const val CHAPTER_TWO = "244-h-4"
        /** A phone's 1080×2400 screen, at 540×1200. */
        const val PHONE_SIZE = "1080x2400"
        const val PHONE_DENSITY = 420
        const val PHONE_SCALE = 0.5f
        /** An unfolded foldable, for two pages side by side, at 690×828. */
        const val UNFOLDED_SIZE = "1840x2208"
        const val UNFOLDED_DENSITY = 420
        const val UNFOLDED_SCALE = 0.375f
        const val WEBP_QUALITY = 85
        const val READER_LAYOUT_MS = 6_000L
        const val SYSTEM_UI_RESTART_MS = 5_000L
        const val STILL_INTERVAL_MS = 500L
        const val STILL_TIMEOUT_MS = 10_000L
        const val SCROLL_X = 540f
        const val SCROLL_FROM_Y = 1800
        const val SCROLL_STEPS = 30
        const val FRAME_MS = 16L
    }
}
