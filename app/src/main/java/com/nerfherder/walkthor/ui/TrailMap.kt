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

/**
 * Settings' own background: a dotted trail winding down both screens as one picture, its places in
 * your lights' colour, over the same fine dots and grain as everywhere else. Drawn once, off the
 * main thread, into a picture for each screen, and let go when Settings closes.
 */
internal object TrailArt {
    // The whole picture: the top screen's 960 by 540, a gap of 24, and the bottom one's 620 by 540 in the middle under it.
    private const val W = 960
    private const val H = 1104
    private const val LOWER_X = 170f
    private const val LOWER_Y = 564f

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
        // (Over the shade, as it is on your games; fainter down the bottom screen, behind the settings' small words.)
        texture(top, w, h)?.let { c.drawBitmap(it, 0f, 0f, Paint().apply { this.color = TextureInk.toArgb(); alpha = ((if (top) 255 else 105) * TEXTURE).toInt().coerceIn(0, 255) }) }
        // (One of each screen's at a time: another colour's goes.)
        made.keys.filter { it.top == top }.forEach { made.remove(it) }
        made[key] = b
        return b
    }

    fun release() = made.clear()

    // ---- the texture, for everywhere ----

    /** Just how strong it is at each spot (a quarter of a picture's memory): the colour goes on as it's drawn. */
    private val plain = java.util.concurrent.ConcurrentHashMap<List<Any>, Bitmap>()

    fun textureReady(top: Boolean, w: Int, h: Int, words: Boolean = true): Bitmap? = plain[listOf(top, w, h, words)]

    /**
     * This screen's part of it, [w] by [h] pixels: a fine grain, as on a matte case, and a tidy grid
     * of tiny dots, strongest where the two screens meet. It fades out along the bottom if there are
     * [words] there. Not on the main thread.
     */
    fun texture(top: Boolean, w: Int, h: Int, words: Boolean = true): Bitmap? {
        val key = listOf(top, w, h, words)
        plain[key]?.let { return it }
        if (w < 2 || h < 2) return null
        val b = runCatching { Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8) }.getOrNull() ?: return null
        // The grain: a different speck for each pixel, and for each two by two (one pixel alone is too small to see on the Thor).
        var seed = if (top) 5 else 11
        fun next(): Float { seed = seed xor (seed shl 13); seed = seed xor (seed ushr 17); seed = seed xor (seed shl 5); return (seed ushr 8) / 16777216f }
        val row = b.rowBytes
        val specks = ByteArray(row * h)
        val pairs = FloatArray(w / 2 + 1)
        for (y in 0 until h) {
            if (y % 2 == 0) for (i in pairs.indices) { val t = next(); pairs[i] = t * t }
            for (x in 0 until w) { val t = next(); specks[y * row + x] = (GRAIN * (0.5f * t * t + 0.5f * pairs[x / 2])).toInt().toByte() }
        }
        b.copyPixelsFromBuffer(java.nio.ByteBuffer.wrap(specks))
        // The dots, in one grid across both screens.
        val c = Canvas(b)
        val k = h / 540f
        c.save()
        c.scale(k, k)
        if (!top) c.translate(-LOWER_X + (w / k - 620f) / 2f, -LOWER_Y) else c.translate((w / k - W) / 2f, 0f)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE }
        val from = if (top) 0 else (LOWER_Y / PITCH).toInt()
        val to = if (top) (540f / PITCH).toInt() else (H / PITCH).toInt()
        for (j in from..to) for (i in -12..(W / PITCH).toInt() + 12) {
            val x = (i + 0.5f) * PITCH; val y = (j + 0.5f) * PITCH
            val dx = (x - W / 2f) / 760f; val dy = (y - H / 2f) / 620f
            val far = kotlin.math.sqrt(dx * dx + dy * dy)
            val on = when { far < 0.2f -> 1f; far < 0.7f -> 1f - 0.67f * (far - 0.2f) / 0.5f; else -> (0.33f - 0.20f * (far - 0.7f) / 0.3f).coerceAtLeast(0.13f) }
            // (Much fainter behind the game's name and description: beside small words they read as full stops.)
            val ex = (x - 710f) / 340f; val ey = (y - 285f) / 225f
            val clear = if (top && words) 0.22f + 0.78f * ((kotlin.math.sqrt(ex * ex + ey * ey) - 0.72f) / 0.28f).coerceIn(0f, 1f) else 1f
            p.alpha = (DOTS * on * clear).toInt()
            c.drawCircle(x, y, 1.15f, p)
        }
        c.restore()
        if (words) {
            // (Gone before the line of buttons, or the name, along the bottom.)
            fun a(v: Float) = (v * 255).toInt() shl 24
            val keep = Paint().apply { xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_IN) }
            keep.shader = android.graphics.LinearGradient(0f, 0f, 0f, h.toFloat(), intArrayOf(a(1f), a(1f), a(if (top) 0.25f else 0f)), floatArrayOf(0f, if (top) 0.80f else 0.68f, 0.92f), android.graphics.Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), keep)
        }
        plain[key] = b
        return b
    }

    /** How strong the dots and the grain are at their strongest, of 255, and how far apart the dots are. */
    private const val DOTS = 76f
    private const val GRAIN = 44f
    private const val PITCH = 16f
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
 * WalkThor's texture: tiny dots and a fine grain, over the art and under everything else, in
 * [color]. The same in the same place on every page, so it stays put as the rest changes.
 */
@Composable
internal fun FineTexture(top: Boolean, color: androidx.compose.ui.graphics.Color, modifier: Modifier = Modifier, strength: Float = 1f, words: Boolean = true) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val w = constraints.maxWidth; val h = constraints.maxHeight
        var picture by remember(w, h) { mutableStateOf(TrailArt.textureReady(top, w, h, words)) }
        val up = remember(w, h) { Animatable(if (picture != null) 1f else 0f) }
        LaunchedEffect(w, h) {
            if (picture == null) picture = withContext(Dispatchers.Default) { TrailArt.texture(top, w, h, words) }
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

/** What it's drawn in: near white, so the colour on screen is your games' own. */
internal val TextureInk = androidx.compose.ui.graphics.Color(0xFFCFD3DA)

/** How strong the texture is everywhere: turn it up or down here. */
internal const val TEXTURE = 1f

/** The texture on the bottom screen. */
@Composable
internal fun BottomTexture() {
    FineTexture(top = false, TextureInk, strength = TEXTURE)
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
        ArtLayer(art, top = false, null) { BACKDROP_ART }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.16f), 0.5f to Color.Black.copy(alpha = 0.10f), 0.92f to Color.Black)))
        FineTexture(top = false, TextureInk, strength = TEXTURE)
    }
    if (open || map.value > 0f) TrailMap(top = false) { map.value }
}
