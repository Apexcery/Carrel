@file:OptIn(ExperimentalReadiumApi::class)

package uk.co.zenithal.carrel.reader

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.Rect
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.MotionEvent
import android.view.PixelCopy
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.webkit.WebView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.children
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import org.readium.r2.navigator.epub.EpubNavigatorFragment
import org.readium.r2.navigator.input.InputListener
import org.readium.r2.navigator.input.Key
import org.readium.r2.navigator.input.KeyEvent
import org.readium.r2.navigator.input.TapEvent
import org.readium.r2.navigator.preferences.ReadingProgression
import org.readium.r2.shared.ExperimentalReadiumApi
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// The page-turning animation, as on the website (web/src/reader/pageTurn.ts). A picture is taken of the page, laid over
// the book, and Readium turns the page underneath it, straight away; then the page curls over (see PageCurl.kt), from
// level with where it was tapped, or following a finger that swipes it: going forward, the page leaving curls over,
// showing the next one under it; going back, the page before curls back over the one showing. With two pages side by
// side, the back of the turning page is the left page of the spread after it, as in a book; with one, paper.

/**
 * Turns the reader's pages with a page curl: from taps at the edges and keys (see [inputListener]), and swipes, which it
 * takes from the activity before the book sees them (see [onTouch]), so the page follows the finger.
 */
internal class PageTurner(private val activity: Activity) {
    /** The book, once it's shown. */
    var navigator: EpubNavigatorFragment? = null
    /** Whether pages turn with the animation: it's chosen, and the phone isn't set to remove animations. */
    var animated = true
    /** Two pages side by side, when the back of the turning page is printed. */
    var twoPages = false
    var paper = 0
    /** The text's colour, for the edge of the turning page. */
    var ink = 0
    /** Where the page turns, in the window: the book and its margins (the margins are part of the page). */
    var area = RectF()
    /** Bars and banners over the book, in the window, whose touches aren't the book's, and that pictures leave out. */
    var covers: List<RectF> = emptyList()
    /** Whether there's a page to turn to, forward or back, from where the book is. */
    var canTurn: (forward: Boolean) -> Boolean = { true }
    /** Where the turns are made, which has the screen's frames to wait on (the reader's composition). */
    var scope: CoroutineScope? = null

    /** Whether a page is turning, from its picture being laid over the book until it's turned, when the footer waits. */
    var turning by mutableStateOf(false)
        private set
    /** Where the turn is drawn (see [Overlay]), once it's ready. */
    private var surface: TurnSurface? = null

    private val painter = CurlPainter(activity.resources.displayMetrics.density)
    private val main = Handler(Looper.getMainLooper())
    private val slop = ViewConfiguration.get(activity).scaledTouchSlop * TAKE_SLOP
    private val fling = ViewConfiguration.get(activity).scaledMinimumFlingVelocity * FLING
    private val longPress = ViewConfiguration.getLongPressTimeout().toLong()

    /** The page as it was before the turn, and the spread after it (for the back of the page, with two). */
    private var before: Bitmap? = null
    private var after: Bitmap? = null
    /** The picture of the page being taken, or taken, ready for the next turn (from the moment the page's touched). */
    private var picture: CompletableDeferred<Bitmap?>? = null
    private var pictureAt = 0L

    // What's drawn: see CurlPainter.
    private var curl: Curl? = null
    private var front: Bitmap? = null
    private var under: Bitmap? = null
    private var printed: Bitmap? = null
    /** Where the printed picture starts in the area (it may be of just the page beside the turning one). */
    private var printedLeft = 0f
    private var live = false
    private var spine = 0f
    private var beside = RectF()
    private var opacity = 1f

    private var job: Job? = null
    /** Whether the book has turned under the page curling over, which can then land straight away for the next turn. */
    private var landing = false
    /** Turns asked for while one was being made (a few), made one after another as soon as that one's done. */
    private val waiting = ArrayDeque<() -> Unit>()
    /** Readium's reports of page turns, a sign it's turned. */
    private var reports = 0

    private val busy get() = job?.isActive == true

    /** Readium has reported a page turn. */
    fun reported() {
        reports++
    }

    /**
     * Turns the page, `forward` or back, with the animation when it's on, lifted level with `grabY` (in the window), or
     * at its bottom corner (null). A turn asked for while one's being made waits for it, so quick turns aren't lost; once
     * the book has turned under it, the page that's curling over lands straight away, as on the website.
     */
    fun turn(forward: Boolean, grabY: Float?) {
        val navigator = navigator ?: return
        if (busy) {
            if (waiting.size < MOST_WAITING) waiting.addLast { turn(forward, grabY) }
            if (landing) job?.cancel()
            return
        }
        if (!canAnimate()) {
            if (forward) navigator.goForward(animated = false) else navigator.goBackward(animated = false)
            return
        }
        if (!canTurn(forward)) return
        start { animate(forward, grabY ?: area.bottom, null) }
    }

    /** Taps at the book's edges turn the page, and arrow keys and space, as Readium's own DirectionalNavigationAdapter does. */
    fun inputListener(navigator: EpubNavigatorFragment) = object : InputListener {
        override fun onTap(event: TapEvent): Boolean {
            val width = navigator.publicationView.width.toFloat()
            val edge = max(EDGE_PX, EDGE_SHARE * width)
            val right = event.point.x >= width - edge
            if (!right && event.point.x > edge) return false
            val at = IntArray(2).also(navigator.publicationView::getLocationInWindow)
            turn(forward = right == ltr(navigator), grabY = at[1] + event.point.y)
            return true
        }

        override fun onKey(event: KeyEvent): Boolean {
            if (event.type != KeyEvent.Type.Down || event.modifiers.isNotEmpty()) return false
            val forward = when (event.key) {
                Key.ArrowUp -> false
                Key.ArrowDown, Key.Space -> true
                Key.ArrowLeft -> !ltr(navigator)
                Key.ArrowRight -> ltr(navigator)
                else -> return false
            }
            turn(forward, null)
            return true
        }
    }

    // Swipes.

    /** What to do with a touch: let the book have it, take the gesture from the book (it's a swipe), or keep it. */
    enum class Touch { Pass, Take, Keep }

    private class Gesture(val pointer: Int, val downX: Float, val downY: Float, val downAt: Long) {
        var swiping = false
        /** The way the swipe turns the page, and the turn following it, if there is one. */
        var forward = true
        var drag: Drag? = null
    }

    /** A finger turning the page: where it went down and where it is (in the window), and how fast it left. */
    private class Drag(val downX: Float, val downY: Float) {
        @Volatile var x = downX
        @Volatile var y = downY
        val released = CompletableDeferred<Float>()
    }

    private var gesture: Gesture? = null
    private val tracker = VelocityTracker.obtain()

    /**
     * Watches touches before the book gets them. A swipe across the page (not a tap, a press that selects text, or a
     * scroll up or down) is taken from the book, and turns the page, following the finger. Touching the page takes its
     * picture, so it's ready the moment a swipe or tap turns it.
     */
    fun onTouch(event: MotionEvent): Touch {
        val navigator = navigator
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                gesture = null
                if (navigator == null || !canAnimate() || !area.contains(event.x, event.y) ||
                    covers.any { it.contains(event.x, event.y) }
                ) return Touch.Pass
                gesture = Gesture(event.getPointerId(0), event.x, event.y, event.eventTime)
                tracker.clear()
                tracker.addMovement(event)
                if (!busy) takePicture()
                return Touch.Pass
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                val g = gesture ?: return Touch.Pass
                if (g.swiping) return Touch.Keep
                gesture = null
                return Touch.Pass
            }
            MotionEvent.ACTION_MOVE -> {
                val g = gesture ?: return Touch.Pass
                val index = event.findPointerIndex(g.pointer).takeIf { it >= 0 } ?: return if (g.swiping) Touch.Keep else Touch.Pass
                tracker.addMovement(event)
                val x = event.getX(index)
                val y = event.getY(index)
                if (g.swiping) {
                    g.drag?.let {
                        it.x = x
                        it.y = y
                    }
                    return Touch.Keep
                }
                val dx = x - g.downX
                val dy = y - g.downY
                when {
                    // Held still long enough to select text, or scrolling up or down: the book's.
                    event.eventTime - g.downAt > longPress || (abs(dy) > slop && abs(dy) >= abs(dx)) -> {
                        gesture = null
                        return Touch.Pass
                    }
                    abs(dx) > slop && abs(dx) > abs(dy) -> {
                        g.swiping = true
                        g.forward = (dx < 0) == ltr(navigator ?: return Touch.Pass)
                        // A swipe while a page is turning turns the next page once it has, like a tap.
                        if (!busy && canTurn(g.forward)) {
                            val drag = Drag(g.downX, g.downY).also {
                                it.x = x
                                it.y = y
                            }
                            g.drag = drag
                            start { animate(g.forward, g.downY, drag) }
                        }
                        return Touch.Take
                    }
                }
                return Touch.Pass
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val g = gesture ?: return Touch.Pass
                gesture = null
                if (!g.swiping) return Touch.Pass
                tracker.addMovement(event)
                tracker.computeCurrentVelocity(1000)
                val drag = g.drag
                when {
                    drag != null -> drag.released.complete(if (event.actionMasked == MotionEvent.ACTION_UP) tracker.getXVelocity(g.pointer) else 0f)
                    event.actionMasked == MotionEvent.ACTION_UP -> turn(g.forward, g.downY)
                }
                return Touch.Keep
            }
        }
        return if (gesture?.swiping == true) Touch.Keep else Touch.Pass
    }

    // The turn.

    private fun start(turn: suspend () -> Unit) {
        val scope = scope ?: return
        turning = true
        job = scope.launch { turn() }.also {
            it.invokeOnCompletion {
                main.post {
                    finish()
                    waiting.removeFirstOrNull()?.invoke()
                }
            }
        }
    }

    /**
     * Turns the page, curling it over by itself (`drag` null) or following the finger (`drag`), lifted level with
     * `grabY` (in the window).
     */
    private suspend fun animate(forward: Boolean, grabY: Float, drag: Drag?) = coroutineScope {
        val navigator = navigator ?: return@coroutineScope
        val book = navigator.publicationView
        val area = RectF(area)
        val width = area.width()
        val height = area.height()
        val ltr = ltr(navigator)
        val at = IntArray(2).also(book::getLocationInWindow)
        // The spine: the middle of two pages side by side (the book's middle, not its margins'), or the side of one.
        // On a whole pixel, so the page beside the turning one and the turning one's flat part meet without a seam.
        spine = if (twoPages) (at[0] - area.left + book.width / 2f).roundToInt().toFloat() else if (ltr) 0f else width
        beside = if (ltr) RectF(0f, 0f, spine, height) else RectF(spine, 0f, width, height)
        // Worked out as if read left to right, and mirrored.
        val pageLeft = if (ltr) spine else width - spine
        val layout = CurlLayout(width, height, pageLeft, width, 0f, height)
        fun local(x: Float) = if (ltr) x - area.left else width - (x - area.left)
        val grab = grabY - area.top

        // The picture taken as the page was touched; or, for a key, or a turn straight after another, one taken now.
        val fresh = picture?.takeIf { SystemClock.uptimeMillis() - pictureAt < PICTURE_FRESH_MS }
        val page = (fresh ?: takePicture()).await() ?: return@coroutineScope
        picture = null
        // Going forward, the page leaving is the picture, and the book turns under it; going back, the page coming back
        // is the book, turned back under the picture of the page showing, whose left page is the turning page's back.
        live = false
        front = if (forward) page else null
        under = if (forward) null else page
        printed = if (twoPages && !forward) page else null
        printedLeft = 0f
        fun show(curled: Curl?, progress: Float) {
            curl = if (ltr) curled else curled?.mirror(width)
            // The shading fades as the page lands on the one beside it, where its back lies as that page; with one
            // page, the back fades as it leaves.
            opacity = min(1f, (1 - progress) / if (twoPages) 0.15f else 0.2f)
            redraw()
        }
        val from: Pt
        val rest: Pt
        val toStart: Pt
        val gain: Float
        if (drag == null) {
            from = Pt(width, grab)
            rest = from
            toStart = from
            gain = 1f
            show(curlAt(layout, grab, if (forward) 0f else 1f), if (forward) 0f else 1f)
        } else {
            // A finger on the turning page holds it there, and that point follows the finger; one elsewhere (too near
            // the spine to turn the page by, or on the other page) turns it by its outer edge, as fast as it moves.
            val down = Pt(local(drag.downX), drag.downY - area.top)
            val reach = (layout.right - layout.left) * HOLD_FROM_SPINE
            val held = if (forward) {
                down.x - layout.left >= reach && down.x <= layout.right
            } else {
                // Going back, the turning page lies over the left page, back up.
                twoPages && layout.landed(down).x - layout.left >= reach && down.x <= layout.left
            }
            from = if (!held) Pt(width, down.y) else if (forward) down else layout.landed(down)
            rest = if (forward) from else layout.landed(from)
            toStart = if (held) down else rest
            gain = if (held) 1f else 2f
            show(curlBetween(layout, from, toStart), if (forward) 0f else 1f)
        }
        // The picture's over the book before it turns: it's shown from the next frame, and Readium turns in a later one.
        withFrameNanos {}

        val shown = shownPage()
        val reportsBefore = reports
        if (forward) navigator.goForward(animated = false) else navigator.goBackward(animated = false)
        var bookTurned = false
        /** Whether the turning page's back is ready to show, or needn't be: only going forward is it copied in. */
        var backReady = !(forward && twoPages)
        val turned = async {
            val moved = turnedFrom(shown, reportsBefore)
            bookTurned = moved
            live = true
            redraw()
            if (moved && !backReady) {
                // The back of the page: the page beside it in the spread now under the picture (where it lands), copied
                // from the screen without the picture.
                val back = beside
                val bitmap = after?.takeIf { it.width == back.width().toInt() && it.height == back.height().toInt() }
                    ?: newBitmap(back.width(), back.height()).also { after = it }
                printed = copyScreen(bitmap, back.left, back.top).await()
                printedLeft = back.left
                redraw()
            }
            backReady = true
            moved
        }

        if (drag == null) {
            // The page starts to lift straight away, while Readium turns the book under it (which can take a moment).
            // Until it has, there's nothing to see under the page, so it lifts no further than its corner; nor until its
            // back is ready, which is copied in then, the heaviest moment of the turn, best while little's moving.
            var elapsed = 0f
            var last = withFrameNanos { it }
            var t = 0f
            while (t < 1) {
                val now = withFrameNanos { it }
                if (turned.isCompleted) {
                    // Readium didn't turn (there was nowhere to turn to): the page lies flat again.
                    if (!bookTurned) return@coroutineScope
                    if (!landing) {
                        landing = true
                        // More turns asked for: on to the next.
                        if (waiting.isNotEmpty()) return@coroutineScope
                    }
                }
                // A frame held up (Readium readying the next chapter, say) moves it on no more than a frame's worth.
                if ((live && backReady) || easeInOut(t) < LIFT_BEFORE_TURNED) elapsed += min((now - last) / 1e6f, LONGEST_STEP_MS)
                last = now
                t = min(1f, elapsed / DURATION_MS)
                val progress = easeInOut(t).let { if (forward) it else 1 - it }
                show(curlAt(layout, grab, progress), progress)
            }
            turned.await()
            return@coroutineScope
        }

        // Following the finger until it lets go.
        val landed = layout.landed(from)
        fun progressAt(to: Pt) = ((from.x - to.x) / (from.x - landed.x)).coerceIn(0f, 1f)
        // The finger moves the page across, and where it's held moves up or down with it, but only in the half of the
        // page it started in: past the middle, it'd swing round to lift from the other corner. How it slants from there
        // is as when it turns by itself (see liftedTo).
        val middle = (layout.top + layout.bottom) / 2
        val upper = from.y < middle
        var grip = from
        fun at(x: Float) = reachable(layout, grip, liftedTo(layout, grip, x))
        var to = at(toStart.x)
        while (!drag.released.isCompleted) {
            withFrameNanos {}
            val y = from.y + drag.y - drag.downY
            grip = Pt(from.x, if (upper) y.coerceIn(layout.top, middle) else y.coerceIn(middle, layout.bottom))
            to = at(min(from.x, toStart.x + (if (ltr) drag.x - drag.downX else drag.downX - drag.x) * gain))
            show(curlBetween(layout, grip, to), progressAt(to))
        }
        // Thrown one way or the other, or let go: turned once it's gone a little way over.
        val velocity = drag.released.await().let { if (ltr) it else -it }
        val progress = progressAt(to)
        val gone = if (forward) progress else 1 - progress
        val turns = when {
            velocity < -fling -> forward
            velocity > fling -> !forward
            else -> gone >= TURNS_AT
        }
        // Going back, the page turned back is flat: it's the point lifted that's where it was.
        val target = when {
            !turns -> rest
            forward -> landed
            else -> from
        }
        // Turning, and the book has: another turn can land it straight away.
        if (turns) landing = bookTurned
        val remaining = abs(progressAt(target) - progress)
        val duration = max(MIN_SETTLE_MS, DURATION_MS * remaining)
        val began = withFrameNanos { it }
        val start = to
        var t = 0f
        while (t < 1) {
            t = withFrameNanos { now -> min(1f, (now - began) / 1e6f / duration) }
            // Easing out, as the page falls the rest of the way.
            val e = 1 - (1 - t) * (1 - t)
            to = at(start.x + (target.x - start.x) * e)
            show(curlBetween(layout, grip, to), progressAt(to))
        }
        // Not turned after all: the book turns back under the picture of the page it was on.
        if (!turns && turned.await()) {
            val now = shownPage()
            val reportsNow = reports
            if (forward) navigator.goBackward(animated = false) else navigator.goForward(animated = false)
            turnedFrom(now, reportsNow)
        } else {
            turned.await()
        }
    }

    private fun finish() {
        job = null
        landing = false
        turning = false
        curl = null
        front = null
        under = null
        printed = null
        live = false
        surface?.clear()
    }

    /** Draws the turn as it is now, on its surface over the book (see [Overlay]). */
    private fun redraw() {
        surface?.render { canvas ->
            // The surface is over the whole window, the bars too: they're left showing.
            for (cover in covers) {
                if (RectF.intersects(cover, area)) canvas.clipOutRect(cover.left - area.left, cover.top - area.top, cover.right - area.left, cover.bottom - area.top)
            }
            painter.draw(canvas, curl, area.width(), area.height(), paper, ink, front, under, live, printed, printedLeft, spine, beside, opacity)
        }
    }

    /**
     * Where the turn is drawn, over the book (and its margins). A surface of its own, layered over the app's window by the
     * system, not drawn in it: so the window (the book's web view, the bars) isn't drawn again for each frame of the turn,
     * and a copy of the window's screen (see [copyScreen]) has the book without the turn over it.
     */
    @Composable
    fun Overlay(modifier: Modifier) {
        AndroidView(factory = { context -> TurnSurface(context).also { surface = it } }, modifier = modifier)
    }

    // Pictures of the book.

    /** Takes a picture of the page as it is now, for the next turn. */
    private fun takePicture(): CompletableDeferred<Bitmap?> {
        val width = area.width()
        val height = area.height()
        val bitmap = if (width < 1 || height < 1) null else before?.takeIf { it.sameSize(width, height) } ?: newBitmap(width, height).also { before = it }
        return copyScreen(bitmap, 0f, 0f).also {
            picture = it
            pictureAt = SystemClock.uptimeMillis()
        }
    }

    /**
     * Copies part of the area the page turns in, from (`left`, `top`) in it, from the screen into the picture: the window
     * as it is, without the turn (on its own surface). With something over the page (the reader's bars), the book's
     * drawn without them instead.
     */
    private fun copyScreen(bitmap: Bitmap?, left: Float, top: Float): CompletableDeferred<Bitmap?> {
        val taking = CompletableDeferred<Bitmap?>()
        if (bitmap == null) return taking.also { it.complete(null) }
        val x = (area.left + left).toInt()
        val y = (area.top + top).toInt()
        val box = Rect(x, y, x + bitmap.width, y + bitmap.height)
        if (covers.any { RectF.intersects(it, area) }) {
            toGraphicsChip(drawBook(bitmap, left, top), taking)
            return taking
        }
        try {
            PixelCopy.request(activity.window, box, bitmap, { result ->
                toGraphicsChip(if (result == PixelCopy.SUCCESS) bitmap else drawBook(bitmap, left, top), taking)
            }, main)
        } catch (_: IllegalArgumentException) {
            toGraphicsChip(drawBook(bitmap, left, top), taking)
        }
        return taking
    }

    /**
     * Hands over a copy of the picture kept on the graphics chip, made in the background. The turn is drawn by a renderer
     * of its own (see [TurnSurface]), which would otherwise send the picture to the chip the first time it drew it,
     * holding up that frame (for a long moment: it's the size of the screen).
     */
    private fun toGraphicsChip(bitmap: Bitmap?, taking: CompletableDeferred<Bitmap?>) {
        if (bitmap == null) {
            taking.complete(null)
            return
        }
        uploads.execute { taking.complete(bitmap.copy(Bitmap.Config.HARDWARE, false) ?: bitmap) }
    }

    /**
     * Draws the book, on its paper, into the picture of part of the area it turns in, from (`left`, `top`) in it; null if
     * it isn't there.
     */
    private fun drawBook(bitmap: Bitmap, left: Float, top: Float): Bitmap? {
        val view = navigator?.view ?: return null
        val canvas = Canvas(bitmap)
        canvas.drawColor(paper)
        val at = IntArray(2).also(view::getLocationInWindow)
        canvas.translate(at[0] - area.left - left, at[1] - area.top - top)
        view.draw(canvas)
        return bitmap
    }

    /** The chapter's web view showing, and how far it's scrolled (to its page). */
    private fun shownPage(): Pair<WebView, Int>? {
        val view = navigator?.view ?: return null
        val box = Rect()
        return webViews(view)
            .filter { it.isShown && it.getGlobalVisibleRect(box) }
            .maxByOrNull { if (it.getGlobalVisibleRect(box)) box.width() * box.height() else 0 }
            ?.let { it to it.scrollX }
    }

    /**
     * Waits for Readium to turn from the page `shown` (another chapter showing, or another page of it), and for the
     * page it's turned to to be drawn; false if it doesn't turn soon (there's nowhere to turn to, say).
     */
    private suspend fun turnedFrom(shown: Pair<WebView, Int>?, reportsBefore: Int): Boolean {
        fun moved() = shownPage().let { now ->
            now != null && (now.first !== shown?.first || abs(now.second - shown.second) > now.first.width / 4)
        }
        withTimeoutOrNull(HOLD_MS) {
            while (!moved() && reports == reportsBefore) withFrameNanos {}
        } ?: return false
        // Readium reports a turn before the page has scrolled to it.
        withTimeoutOrNull(SCROLL_MS) {
            while (!moved()) withFrameNanos {}
        }
        shownPage()?.first?.let { drawn(it) }
        withFrameNanos {}
        return true
    }

    /** Waits for the web view to have drawn what it shows now (or a moment, should it not say). */
    private suspend fun drawn(webView: WebView) {
        withTimeoutOrNull(DRAWN_MS) {
            suspendCancellableCoroutine { done ->
                webView.postVisualStateCallback(0, object : WebView.VisualStateCallback() {
                    override fun onComplete(requestId: Long) {
                        if (done.isActive) done.resume(Unit)
                    }
                })
            }
        }
    }

    /**
     * Whether a page can turn with the animation: it's chosen, the phone isn't set to remove animations, and there's
     * somewhere to draw it.
     */
    private fun canAnimate() = animated && !area.isEmpty && surface?.ready == true &&
        Settings.Global.getFloat(activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f

    private fun ltr(navigator: EpubNavigatorFragment) = navigator.overflow.value.readingProgression != ReadingProgression.RTL

    private fun Bitmap.sameSize(width: Float, height: Float) = this.width == width.toInt() && this.height == height.toInt()

    private fun newBitmap(width: Float, height: Float) = Bitmap.createBitmap(width.toInt(), height.toInt(), Bitmap.Config.ARGB_8888)

    private companion object {
        /** Where pictures are copied to the graphics chip (see [toGraphicsChip]): one at a time, off the main thread. */
        val uploads: ExecutorService by lazy { Executors.newSingleThreadExecutor() }

        /** How long the page takes to curl over by itself. */
        const val DURATION_MS = 650f
        /** How far over the page curls by itself (eased) before the book has turned under it. */
        const val LIFT_BEFORE_TURNED = 0.06f
        /** The furthest one frame moves the curl on, however long it took. */
        const val LONGEST_STEP_MS = 50f
        /** The quickest it falls the rest of the way once a finger lets go of it. */
        const val MIN_SETTLE_MS = 160f
        /** The longest the page is held still waiting for Readium to turn it (it may be loading the next chapter). */
        const val HOLD_MS = 3000L
        /** How long Readium has to scroll to the page it's reported, and the web view to draw it. */
        const val SCROLL_MS = 500L
        const val DRAWN_MS = 300L
        /** How far a swipe goes before it's taken from the book, of the system's touch slop: before the book's own (twice it). */
        const val TAKE_SLOP = 0.6f
        /** How fast a finger lets go to throw the page, of the system's least fling speed. */
        const val FLING = 4f
        /** The most turns kept waiting for the one being made. */
        const val MOST_WAITING = 4
        /** How far over a page that's let go of (not thrown) is to turn. */
        const val TURNS_AT = 0.15f
        /** How long a picture of the page, taken as it's touched, is good for (the page doesn't change in that time). */
        const val PICTURE_FRESH_MS = 1500L
        /** How far from the spine a finger holds the page, of its width; nearer, it turns it by its edge. */
        const val HOLD_FROM_SPINE = 0.25f
        /** Readium's edges that turn the page when tapped: a share of the width, but no narrower than a size in pixels. */
        const val EDGE_SHARE = 0.3f
        const val EDGE_PX = 80f
    }
}

/**
 * A transparent surface the turn's drawn on, layered over the app's window by the system (see [PageTurner.Overlay]).
 * It's always there, clear when no page is turning, so it's ready the moment one does.
 */
internal class TurnSurface(context: Context) : SurfaceView(context), SurfaceHolder.Callback {
    var ready = false
        private set

    init {
        setZOrderOnTop(true)
        holder.setFormat(PixelFormat.TRANSLUCENT)
        holder.addCallback(this)
    }

    /** Draws a frame: clear, then whatever `draw` draws. */
    fun render(draw: (Canvas) -> Unit) {
        if (!ready) return
        val canvas = try {
            holder.lockHardwareCanvas()
        } catch (_: IllegalStateException) {
            null
        } ?: return
        try {
            canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
            draw(canvas)
        } finally {
            holder.unlockCanvasAndPost(canvas)
        }
    }

    fun clear() = render {}

    override fun surfaceCreated(holder: SurfaceHolder) {
        ready = true
        clear()
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = clear()

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        ready = false
    }
}

/** The web views in the view, at any depth. */
internal fun webViews(view: View): Sequence<WebView> = when (view) {
    is WebView -> sequenceOf(view)
    is ViewGroup -> view.children.flatMap(::webViews)
    else -> emptySequence()
}
