package com.nerfherder.walkthor.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.exp

/**
 * Settings' own background, with Game art's look: a map's contour lines in your lights' colour,
 * and a dotted trail winding down it, as one picture across both screens. Drawn once, off the main
 * thread, into a picture for each screen, and let go when Settings closes.
 */
internal object TrailArt {
    // The whole picture: the top screen's 960 by 540, a gap of 24, and the bottom one's 620 by 540 in the middle under it.
    private const val W = 960
    private const val H = 1104
    private const val STEP = 8
    private const val LOWER_X = 170f
    private const val LOWER_Y = 564f

    /** The contour lines as short pieces (x, y, x, y…): every fourth one is a stronger one. */
    private class Lines(val thin: FloatArray, val strong: FloatArray)

    private val lines: Lines by lazy {
        // Hills and hollows, always the same ones.
        var seed = 19L
        fun r(): Float { seed = seed * 16807 % 2147483647; return seed / 2147483647f }
        val hills = List(11) { floatArrayOf(r() * 1060 - 50, r() * 1200 - 50, 120 + r() * 230, (if (r() < 0.35f) -1f else 1f) * (0.6f + r() * 0.9f)) }
        val nx = W / STEP + 1; val ny = H / STEP + 1
        val height = Array(ny) { j -> FloatArray(nx) { i ->
            var v = 0f
            for (h in hills) { val dx = i * STEP - h[0]; val dy = j * STEP - h[1]; v += h[3] * exp(-(dx * dx + dy * dy) / (h[2] * h[2])) }
            v
        } }
        val thin = ArrayList<Float>(40_000); val strong = ArrayList<Float>(16_000)
        val at = FloatArray(8)
        for (n in 0 until 28) {
            val level = -1f + n * 0.13f
            val out = if (n % 4 == 0) strong else thin
            for (j in 0 until ny - 1) for (i in 0 until nx - 1) {
                val a = height[j][i] - level; val b = height[j][i + 1] - level
                val c = height[j + 1][i + 1] - level; val d = height[j + 1][i] - level
                // Where the line crosses this square's sides.
                var k = 0
                val x = (i * STEP).toFloat(); val y = (j * STEP).toFloat(); val s = STEP.toFloat()
                if (a * b < 0) { at[k++] = x + s * a / (a - b); at[k++] = y }
                if (b * c < 0) { at[k++] = x + s; at[k++] = y + s * b / (b - c) }
                if (c * d < 0) { at[k++] = x + s - s * c / (c - d); at[k++] = y + s }
                if (d * a < 0) { at[k++] = x; at[k++] = y + s - s * d / (d - a) }
                var m = 0
                while (m + 3 < k) { for (q in 0..3) out += at[m + q]; m += 4 }
            }
        }
        Lines(thin.toFloatArray(), strong.toFloatArray())
    }

    private data class Key(val top: Boolean, val w: Int, val h: Int, val color: Int)
    private val made = java.util.concurrent.ConcurrentHashMap<Key, Bitmap>()

    fun ready(top: Boolean, w: Int, h: Int, color: Int): Bitmap? = made[Key(top, w, h, color)]

    /** This screen's part of it, [w] by [h] pixels. Not on the main thread. */
    fun make(top: Boolean, w: Int, h: Int, color: Int): Bitmap? {
        val key = Key(top, w, h, color)
        made[key]?.let { return it }
        if (w < 2 || h < 2) return null
        val b = runCatching { Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888) }.getOrNull() ?: return null
        val c = Canvas(b)
        c.drawColor(android.graphics.Color.BLACK)
        val k = h / 540f
        c.save()
        c.scale(k, k)
        // (On a screen of another width, still down the middle of the picture.)
        if (!top) c.translate(-LOWER_X + (w / k - 620f) / 2f, -LOWER_Y) else c.translate((w / k - W) / 2f, 0f)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
        // (Each set drawn solid, then faded as one, so the ends of its pieces don't show as beads.)
        p.color = color; p.alpha = 255
        c.saveLayerAlpha(null, 56); p.strokeWidth = 0.9f; c.drawLines(lines.thin, p); c.restore()
        c.saveLayerAlpha(null, 107); p.strokeWidth = 1.5f; c.drawLines(lines.strong, p); c.restore()
        // The trail, and two places along it. (Down the bottom screen it keeps to the gap between the sections and the settings.)
        val trail = android.graphics.Path().apply {
            moveTo(-10f, 410f)
            cubicTo(120f, 330f, 160f, 500f, 270f, 440f)
            cubicTo(380f, 380f, 400f, 300f, 440f, 400f)
            cubicTo(480f, 500f, 312f, 520f, 316f, 640f)
            cubicTo(320f, 760f, 328f, 800f, 317f, 900f)
            cubicTo(306f, 1000f, 308f, 1040f, 318f, 1120f)
        }
        p.color = android.graphics.Color.WHITE; p.alpha = 204; p.strokeWidth = 3.2f
        p.pathEffect = android.graphics.DashPathEffect(floatArrayOf(0.1f, 11.9f), 0f)
        c.drawPath(trail, p)
        p.pathEffect = null; p.style = Paint.Style.FILL; p.color = color
        c.drawCircle(270f, 440f, 6f, p); c.drawCircle(316f, 640f, 6f, p)
        c.restore()
        // Darker where the words are.
        val shade = Paint()
        shade.shader = if (top) android.graphics.LinearGradient(0f, 0f, w.toFloat(), 0f, intArrayOf(0, 0, 0xBB000000.toInt(), 0xDD000000.toInt()), floatArrayOf(0f, 0.3f, 0.56f, 1f), android.graphics.Shader.TileMode.CLAMP)
        else android.graphics.LinearGradient(0f, 0f, w.toFloat(), 0f, intArrayOf(0x66000000, 0xBB000000.toInt(), 0xCC000000.toInt()), floatArrayOf(0f, 0.32f, 1f), android.graphics.Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), shade)
        // (One of each screen's at a time: another colour's goes.)
        made.keys.filter { it.top == top }.forEach { made.remove(it) }
        made[key] = b
        return b
    }

    fun release() = made.clear()

    // ---- the lines alone, for everywhere else ----

    /** Just how strong the lines are at each spot (a quarter of a picture's memory): the colour goes on as they're drawn. */
    private val plain = java.util.concurrent.ConcurrentHashMap<List<Any>, Bitmap>()

    fun linesReady(top: Boolean, w: Int, h: Int, words: Boolean = true): Bitmap? = plain[listOf(top, w, h, words)]

    /** This screen's part of the lines, [w] by [h] pixels, fainter where the [words] are, if there are any. Not on the main thread. */
    fun lines(top: Boolean, w: Int, h: Int, words: Boolean = true): Bitmap? {
        val key = listOf(top, w, h, words)
        plain[key]?.let { return it }
        if (w < 2 || h < 2) return null
        val b = runCatching { Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8) }.getOrNull() ?: return null
        val c = Canvas(b)
        val k = h / 540f
        c.save()
        c.scale(k, k)
        if (!top) c.translate(-LOWER_X + (w / k - 620f) / 2f, -LOWER_Y) else c.translate((w / k - W) / 2f, 0f)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; color = android.graphics.Color.WHITE }
        c.saveLayerAlpha(null, 56); p.strokeWidth = 0.9f; c.drawLines(lines.thin, p); c.restore()
        c.saveLayerAlpha(null, 107); p.strokeWidth = 1.5f; c.drawLines(lines.strong, p); c.restore()
        c.restore()
        val keep = Paint().apply { xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_IN) }
        fun a(v: Float) = (v * 255).toInt() shl 24
        if (!words) { plain[key] = b; return b }
        if (top) {
            // (Nearly gone behind the game's name and description.)
            keep.shader = android.graphics.RadialGradient(0f, 0f, 1f, intArrayOf(a(0.18f), a(0.18f), a(1f)), floatArrayOf(0f, 0.62f, 1f), android.graphics.Shader.TileMode.CLAMP).apply {
                setLocalMatrix(android.graphics.Matrix().apply { setScale(350f * k, 235f * k); postTranslate(w * 0.735f, 285f * k) })
            }
            c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), keep)
        }
        // (And before the line of buttons, or the name, along the bottom.)
        keep.shader = android.graphics.LinearGradient(0f, 0f, 0f, h.toFloat(), intArrayOf(a(1f), a(1f), a(if (top) 0.25f else 0f)), floatArrayOf(0f, if (top) 0.80f else 0.68f, 0.92f), android.graphics.Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), keep)
        plain[key] = b
        return b
    }
}

/** The map, on this screen. [alpha] is read as it's drawn. */
@Composable
internal fun TrailMap(top: Boolean, modifier: Modifier = Modifier, alpha: () -> Float = { 1f }) {
    val color = lightsAccent().toArgb()
    BoxWithConstraints(modifier.fillMaxSize()) {
        val w = constraints.maxWidth; val h = constraints.maxHeight
        var picture by remember(color, w, h) { mutableStateOf(TrailArt.ready(top, w, h, color)) }
        // (Fades up by itself if it had to be drawn first.)
        val up = remember(color, w, h) { Animatable(if (picture != null) 1f else 0f) }
        LaunchedEffect(color, w, h) {
            if (picture == null) picture = withContext(Dispatchers.Default) { TrailArt.make(top, w, h, color) }
            up.animateTo(1f, tween(260))
        }
        picture?.let {
            Image(it.asImageBitmap(), contentDescription = null, contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha() * up.value })
        }
    }
}

/**
 * Settings' map lines, throughout WalkThor: over the art and under everything else, in [color] (the
 * game's or app's own). The same ones in the same place on every page, so they stay put as the rest changes.
 */
@Composable
internal fun MapLines(top: Boolean, color: androidx.compose.ui.graphics.Color, modifier: Modifier = Modifier, strength: Float = 1f, words: Boolean = true) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val w = constraints.maxWidth; val h = constraints.maxHeight
        var picture by remember(w, h) { mutableStateOf(TrailArt.linesReady(top, w, h, words)) }
        val up = remember(w, h) { Animatable(if (picture != null) 1f else 0f) }
        LaunchedEffect(w, h) {
            if (picture == null) picture = withContext(Dispatchers.Default) { TrailArt.lines(top, w, h, words) }
            up.animateTo(1f, tween(300))
        }
        picture?.let {
            Image(
                it.asImageBitmap(), contentDescription = null, contentScale = ContentScale.FillBounds,
                colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(color),
                modifier = Modifier.fillMaxSize().graphicsLayer { alpha = up.value * strength },
            )
        }
    }
}

/** The lines on the bottom screen: in the colour of the game you're on, or of the app on the Apps side. */
@Composable
internal fun BottomMapLines(apps: Boolean) {
    val app by AppsTop.current.collectAsState()
    val games = gameColor()
    val target = if (apps) app?.let { a -> remember(a.packageName) { readable(iconTint(a.icon)) } } ?: games else games
    val color by androidx.compose.animation.animateColorAsState(target, tween(320), label = "lines")
    MapLines(top = false, color)
}

/**
 * Behind the bottom screen as Settings opens and closes: the art of the game you're on gives way
 * to the map, and back. [away] (0 to 1): how far what's in front has faded, on its way to the other.
 */
@Composable
internal fun SettingsBehind(open: Boolean, fromGames: Boolean, away: () -> Float) {
    val map = remember { Animatable(if (open) 1f else 0f) }
    LaunchedEffect(open) {
        map.animateTo(if (open) 1f else 0f, tween(620, easing = FastOutSlowInEasing))
        if (!open) { kotlinx.coroutines.delay(1_500); TrailArt.release() }
    }
    val spot by Frontend.spotlight.collectAsState()
    val art = if (fromGames) spot?.let { it.hero ?: it.cover } else null
    if (art != null) Box(Modifier.fillMaxSize().graphicsLayer { alpha = if (open) 1f - map.value else away() * (1f - map.value) }) {
        ArtLayer(art, top = false, null) { 0.44f }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.16f), 0.5f to Color.Black.copy(alpha = 0.10f), 0.92f to Color.Black)))
        MapLines(top = false, gameColor())
    }
    if (open || map.value > 0f) TrailMap(top = false) { map.value }
}
