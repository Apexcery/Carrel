package uk.co.zenithal.carrel.reader

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import java.util.WeakHashMap
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

// The page curl, as on the website (web/src/reader/pageCurl.ts): where a turning page folds, and the back of it as it
// curls over. A point of the page is lifted and moved: by the animation, from its outer edge across to the far side of
// the spine, drawn in towards the middle of the page as it goes; or by a finger, wherever it goes. The page folds along
// the line halfway between where that point was and where it is, and the part beyond the fold lies over the rest of the
// page, back side up. Lifted at a corner, the fold runs at a slant; from the middle, straight.

internal data class Pt(val x: Float, val y: Float)

/**
 * The turning page, in the pixels of the area it turns in, with the page as it'd be read left to right: a book read
 * right to left is mirrored before and after (see [mirror]). Its left edge is the spine: the left of one page, or the
 * middle of two side by side.
 */
internal data class CurlLayout(val width: Float, val height: Float, val left: Float, val right: Float, val top: Float, val bottom: Float) {
    /** Where a point on the page lies once the page has turned over: mirrored across the spine. */
    fun landed(p: Pt) = Pt(2 * left - p.x, p.y)
}

/** A page curled over: where it folds, what of it's lifted, and its back. */
internal class Curl(
    /** A point on the fold, and the way across it towards the lifted part (a unit vector). */
    val fold: Pt,
    val normal: Pt,
    /** The part of the page this side of the fold, still lying flat (it always has the spine). */
    val flat: List<Pt>,
    /** The part of the page beyond the fold, lifted off what's under it. */
    val lifted: List<Pt>,
    /** The lifted part, folded over: the back of the page. */
    val back: List<Pt>,
    /** How far the back reaches from the fold. */
    val depth: Float,
)

/** How far the lifted point is drawn in towards the middle of the page halfway over, of how far it is from it. */
private const val BEND = 0.56f

/**
 * The page curled `progress` of the way over (0 flat, 1 turned) by the animation, lifted at its outer edge `grab` down
 * it (where it was tapped: at a corner, or straight from the middle).
 */
internal fun curlAt(layout: CurlLayout, grab: Float, progress: Float): Curl? {
    val from = Pt(layout.right, grab.coerceIn(layout.top, layout.bottom))
    return curlBetween(layout, from, liftedTo(layout, from, layout.right + (2 * layout.left - 2 * layout.right) * progress))
}

/**
 * Where the page's point `from` is when it's been moved `x` across, on its way to landing the far side of the spine:
 * drawn in towards the middle (up or down) as it goes, and back out as it lands. So how far up or down it goes is
 * from where it started: lifted near the top, the top corner leads; from the middle, it goes straight across.
 */
internal fun liftedTo(layout: CurlLayout, from: Pt, x: Float): Pt {
    val across = from.x - layout.landed(from).x
    val progress = if (across > 0) ((from.x - x) / across).coerceIn(0f, 1f) else 0f
    return Pt(x, from.y + ((layout.top + layout.bottom) / 2 - from.y) * BEND * sin(PI.toFloat() * progress))
}

/** The page with its point `from` lifted and moved to `to` (as far as it can go). */
internal fun curlBetween(layout: CurlLayout, from: Pt, to: Pt): Curl? {
    val moved = reachable(layout, from, to)
    val dx = from.x - moved.x
    val dy = from.y - moved.y
    val length = hypot(dx, dy)
    if (length < 0.5f || dx <= 0) return null
    val normal = Pt(dx / length, dy / length)
    val fold = Pt((from.x + moved.x) / 2, (from.y + moved.y) / 2)
    fun beyond(p: Pt) = (p.x - fold.x) * normal.x + (p.y - fold.y) * normal.y
    val page = listOf(Pt(layout.left, layout.top), Pt(layout.right, layout.top), Pt(layout.right, layout.bottom), Pt(layout.left, layout.bottom))
    val lifted = clip(page, ::beyond)
    if (lifted.size < 3) return null
    val back = lifted.map { p ->
        val d = beyond(p)
        Pt(p.x - 2 * d * normal.x, p.y - 2 * d * normal.y)
    }
    return Curl(fold, normal, clip(page) { -beyond(it) }, lifted, back, lifted.maxOf(::beyond))
}

/**
 * Where `to` is as near as the page's point `from` can get to it. The page stays fixed at the spine, as paper doesn't
 * stretch: the point can come no nearer the far side than it started from either end of the spine, which keeps the
 * whole spine on the flat side of the fold.
 */
internal fun reachable(layout: CurlLayout, from: Pt, to: Pt): Pt {
    var at = to
    for (end in listOf(Pt(layout.left, layout.top), Pt(layout.left, layout.bottom), Pt(layout.left, layout.top))) {
        at = within(at, end, hypot(from.x - end.x, from.y - end.y))
    }
    return at
}

/** The point, moved straight towards `centre` if it's further than `radius` from it. */
private fun within(point: Pt, centre: Pt, radius: Float): Pt {
    val d = hypot(point.x - centre.x, point.y - centre.y)
    if (d <= radius || d == 0f) return point
    return Pt(centre.x + (point.x - centre.x) * radius / d, centre.y + (point.y - centre.y) * radius / d)
}

/** The part of the polygon where `side` isn't negative (Sutherland–Hodgman, against one line). */
private fun clip(polygon: List<Pt>, side: (Pt) -> Float): List<Pt> {
    val out = mutableListOf<Pt>()
    polygon.forEachIndexed { i, p ->
        val q = polygon[(i + 1) % polygon.size]
        val sp = side(p)
        val sq = side(q)
        if (sp >= 0) out += p
        if ((sp >= 0) != (sq >= 0)) {
            val t = sp / (sp - sq)
            out += Pt(p.x + (q.x - p.x) * t, p.y + (q.y - p.y) * t)
        }
    }
    return out
}

/** The curl for a book read right to left: the same, mirrored in the area it turns in. */
internal fun Curl.mirror(width: Float): Curl {
    fun flip(p: Pt) = Pt(width - p.x, p.y)
    return Curl(flip(fold), Pt(-normal.x, normal.y), flat.map(::flip), lifted.map(::flip), back.map(::flip), depth)
}

/** Easing in and out, as a hand lifts the page and lays it down. */
internal fun easeInOut(t: Float) = (1 - cos(PI.toFloat() * t)) / 2

/**
 * Draws a page turning over the book, in the area it turns in. What's on each part of the area is a picture, or the
 * book itself under it (null; paper until the book has turned underneath, `live` false):
 * - `front`: everywhere but where the page is lifted, which is the turning page going forward, and the page it's
 *   turning back onto going back;
 * - `under`: where the page is lifted, the page under it;
 * - the back: with two pages side by side, `printed` with the page that's on the back of the turning one (the left
 *   page of the spread after it), turned over with it; with one, plain paper.
 */
internal class CurlPainter(
    /** Pixels to the website's CSS pixels, which the shading's distances are in. */
    private val density: Float,
) {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val plain = Paint(Paint.ANTI_ALIAS_FLAG)
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
    }
    private val image = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val matrix = Matrix()
    /** Each picture's fill (the pictures are kept and drawn into again, so there are only ever a few). */
    private val shaders = WeakHashMap<Bitmap, BitmapShader>()

    fun draw(
        canvas: Canvas,
        curl: Curl?,
        width: Float,
        height: Float,
        paper: Int,
        /** The text's colour, for the edge of the turning page. */
        ink: Int,
        front: Bitmap?,
        under: Bitmap?,
        live: Boolean,
        printed: Bitmap?,
        /** Where the printed picture starts in the area (it may be of just the page the back shows). */
        printedLeft: Float,
        spine: Float,
        /** The rest of the area, beside the turning page (the other page of two), on whole pixels; empty with one. */
        beside: RectF,
        /** How strongly the shading, and a plain paper back, show: they fade as the page lands (or, with one, leaves). */
        opacity: Float,
    ) {
        // Each part is drawn as a shape filled with its picture, all of them simple (convex) shapes: the graphics chip
        // draws those directly, where cutting a picture to a shape (a clip) has it make a mask of the screen each frame.
        canvas.save()
        canvas.clipRect(0f, 0f, width, height)
        if (curl == null) {
            fillWith(front, live, paper, null)?.let { canvas.drawRect(0f, 0f, width, height, it) }
            canvas.restore()
            return
        }
        // Everywhere but where the page is lifted: the page beside it, and the turning page's part still lying flat.
        fillWith(front, live, paper, null)?.let {
            if (!beside.isEmpty) canvas.drawRect(beside, it)
            canvas.drawPath(trace(path, curl.flat), it)
        }
        // Where it's lifted, the page under it, in its shadow near the fold.
        trace(path, curl.lifted)
        fillWith(under, live, paper, null)?.let { canvas.drawPath(path, it) }
        fill.alpha = 255
        val shadow = floatArrayOf(0f, min(40f * density, curl.depth))
        fill.shader = gradient(curl, 1f, shadow, intArrayOf(shade(0.16f * opacity), shade(0f)))
        canvas.drawPath(path, fill)
        fill.shader = null

        // The back's shadow, falling away from the fold: layers of the back a little bigger each time, under the back.
        for ((reach, alpha) in SHADOW_LAYERS) {
            val spread = reach * density
            fill.color = shade(alpha * opacity)
            val away = Pt(-curl.normal.x * spread * 0.5f, -curl.normal.y * spread * 0.5f)
            canvas.drawPath(trace(path, grown(curl.back, spread, away)), fill)
        }

        // The back: the page printed on it, turned over with the page, or paper.
        trace(path, curl.back)
        if (printed != null) {
            // The printed page as it lies once turned (mirrored across the spine), folded over with the page: reflected
            // in the fold. Both are their own inverse, so this takes the picture's points to where they show.
            val (nx, ny) = curl.normal
            val along = 2 * (curl.fold.x * nx + curl.fold.y * ny)
            matrix.setValues(
                floatArrayOf(1 - 2 * nx * nx, -2 * nx * ny, along * nx, -2 * nx * ny, 1 - 2 * ny * ny, along * ny, 0f, 0f, 1f),
            )
            matrix.preScale(-1f, 1f, spine, 0f)
            matrix.preTranslate(printedLeft, 0f)
            fillWith(printed, live, paper, matrix)?.let { canvas.drawPath(path, it) }
        } else if (opacity > 0) {
            fill.color = paper
            fill.alpha = (255 * opacity).toInt().coerceIn(0, 255)
            canvas.drawPath(path, fill)
            fill.alpha = 255
        }
        // Shaded: deep in the fold, then lying flat. Never lighter than the paper: a light band reads as see-through.
        val depth = curl.depth
        fill.shader = gradient(
            curl,
            -1f,
            floatArrayOf(0f, min(6f * density, depth * 0.1f), min(30f * density, depth * 0.4f), max(1f, depth)),
            intArrayOf(shade(0.12f * opacity), shade(0.04f * opacity), shade(0f), shade(0.03f * opacity)),
        )
        canvas.drawPath(path, fill)
        fill.shader = null
        // A fine edge round the turning page, in the ink's colour, so it stands out from the page it lies over (the same
        // paper), on a dark theme too, where its shadow hardly shows.
        if (opacity > 0) {
            edge.color = ink
            edge.alpha = (255 * EDGE_ALPHA * opacity).toInt().coerceIn(0, 255)
            edge.strokeWidth = EDGE_WIDTH * density
            canvas.drawPath(path, edge)
        }
        canvas.restore()
    }

    /**
     * What to fill a part with: its picture (placed by `placed`, or where it was taken), paper while the book under it
     * hasn't turned yet, or nothing (null), where the book shows through.
     */
    private fun fillWith(picture: Bitmap?, live: Boolean, paper: Int, placed: Matrix?): Paint? = when {
        picture != null -> image.apply {
            shader = shaders.getOrPut(picture) { BitmapShader(picture, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
                .apply { setLocalMatrix(placed) }
        }
        !live -> plain.apply { color = paper }
        else -> null
    }

    /** A gradient from the fold, `towards` the lifted side (1) or away from it (-1), its stops at distances in pixels. */
    private fun gradient(curl: Curl, towards: Float, distances: FloatArray, colours: IntArray): Shader {
        val reach = max(1f, distances.max())
        val (fx, fy) = curl.fold
        val positions = FloatArray(distances.size) { i -> min(1f, distances[i] / reach) }
        // The stops must go up, which they mightn't for a shallow back.
        for (i in 1 until positions.size) positions[i] = max(positions[i], positions[i - 1])
        return LinearGradient(fx, fy, fx + curl.normal.x * towards * reach, fy + curl.normal.y * towards * reach, colours, positions, Shader.TileMode.CLAMP)
    }

    private fun trace(into: Path, points: List<Pt>): Path {
        into.rewind()
        points.forEachIndexed { i, p -> if (i == 0) into.moveTo(p.x, p.y) else into.lineTo(p.x, p.y) }
        into.close()
        return into
    }
}

/** Black, `alpha` opaque. */
private fun shade(alpha: Float) = (alpha.coerceIn(0f, 1f) * 255).toInt() shl 24

/** The turning page's edge: how wide (in the website's CSS pixels), and how strongly it shows. */
private const val EDGE_WIDTH = 1f
private const val EDGE_ALPHA = 0.28f

/** The back's shadow: how far out each layer reaches (pixels), and how dark it is. */
private val SHADOW_LAYERS = listOf(3f to 0.06f, 8f to 0.045f, 15f to 0.03f, 24f to 0.02f)

/** The polygon grown by `by` pixels out from its middle, and moved by `shift`. */
private fun grown(points: List<Pt>, by: Float, shift: Pt): List<Pt> {
    val mx = points.sumOf { it.x.toDouble() }.toFloat() / points.size
    val my = points.sumOf { it.y.toDouble() }.toFloat() / points.size
    return points.map { p ->
        val d = hypot(p.x - mx, p.y - my).takeIf { it > 0 } ?: 1f
        Pt(p.x + (p.x - mx) / d * by + shift.x, p.y + (p.y - my) / d * by + shift.y)
    }
}
