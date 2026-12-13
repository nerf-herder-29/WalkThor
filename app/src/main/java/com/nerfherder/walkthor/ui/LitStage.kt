package com.nerfherder.walkthor.ui

import androidx.compose.animation.core.VectorConverter
import kotlinx.coroutines.launch
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import kotlin.math.max

/**
 * The "Lit" background: games and apps set out like objects on a deep charcoal surface with a
 * fine grain, each glossy with a soft shadow beneath it, and a soft light from above on the one
 * you're on while the rest sit in gentle shadow. Works with every layout: each reports where its
 * chosen piece is ([litSpot]) and the light follows it.
 */
object Lit {
    /** Where every piece is on the screen, by screen and number (kept as they move; not state). */
    internal val rects = HashMap<String, Rect>()
    /** The piece you're on, for each screen ("games", "apps"). */
    val chosen = mutableStateMapOf<String, Int>()
    /** Each screen's chosen one's system colour (its outline's), which tints the light. */
    val tints = mutableStateMapOf<String, Color>()
    /** Bumped when the chosen piece moves, so the light follows it. */
    internal val moved = androidx.compose.runtime.mutableIntStateOf(0)
    /**
     * Counts arrivals on an island (games or apps): the light and ring start afresh where they
     * land rather than sweeping over from the island you left.
     */
    val swaps = androidx.compose.runtime.mutableIntStateOf(0)
    /** After the islands settle: catch up with where everything ended up. */
    fun settled() { swaps.intValue++; moved.intValue++ }
    /** Which copy of each screen is showing it (see [LitChosen]). */
    internal val owners = HashMap<String, Any>()
    /**
     * Where piece [i] of screen [key] sits across a screen [width] px wide, -1 (left edge) to 1
     * (right): for placing its sound between the speakers. 0 if it hasn't been laid out yet.
     */
    fun panOf(key: String, i: Int, width: Float): Float {
        val r = rects["$key#$i"] ?: return 0f
        if (width <= 0f) return 0f
        return ((r.center.x / width) * 2f - 1f).coerceIn(-1f, 1f)
    }

    /** Forgets every screen (for the screenshots). */
    fun clear() { rects.clear(); chosen.clear(); owners.clear() }

    internal fun rect(key: String): Rect? = chosen[key]?.let { rects["$key#$it"] }
}

/** True while the Lit background is on: pieces get their gloss and shadow. */
val LocalLit = compositionLocalOf { false }

/**
 * Keeps where piece [i] of screen [key] is, so the light can go straight to whichever you move
 * to (every piece reports, not just the chosen one: a piece that hasn't moved wouldn't report
 * again when it's chosen).
 */
fun Modifier.litSpot(key: String, i: Int): Modifier = onGloballyPositioned {
    val r = it.boundsInRoot()
    val k = "$key#$i"
    if (Lit.rects[k] != r) {
        Lit.rects[k] = r
        // (Not while the islands zoom between games and apps: everything moves every frame then,
        // and the light and ring are hidden anyway. They catch up once it settles.)
        if (Lit.chosen[key] == i && !CloudSwap.moving.value) Lit.moved.intValue++
    }
}

/**
 * Says which piece of screen [key] you're on (call from the layout). Each copy of a screen owns its
 * key while it's shown, so a copy on its way out (coming back from a game, the old one can linger
 * a frame or two after the new one has settled) can't wipe the one that's there now.
 */
@Composable
fun LitChosen(key: String, i: Int, tint: Color? = null) {
    val me = remember { Any() }
    androidx.compose.runtime.SideEffect {
        Lit.owners[key] = me
        if (Lit.chosen[key] != i) Lit.chosen[key] = i
        if (tint == null) Lit.tints.remove(key) else if (Lit.tints[key] != tint) Lit.tints[key] = tint
    }
    // Once its pieces have been laid out: look again, so the light finds them even if none moved.
    androidx.compose.runtime.LaunchedEffect(key) {
        androidx.compose.runtime.withFrameNanos { }
        Lit.moved.intValue++
    }
    // When this screen goes (games and apps each leave once you've moved to the other), it stops
    // being chosen, so the light doesn't go looking for it. (Where its pieces were is kept: a new
    // copy's pieces write over it as they're laid out, and it's never read while not chosen.)
    androidx.compose.runtime.DisposableEffect(key) {
        onDispose {
            if (Lit.owners[key] === me) {
                Lit.owners.remove(key)
                Lit.chosen.remove(key)
                Lit.tints.remove(key)
            }
        }
    }
}

/**
 * A soft shadow on the surface just under a piece (Lit only). [lifted]: the piece floats a little
 * higher, so the shadow is wider, softer and further below.
 */
@Composable
fun Modifier.litShadow(lifted: Boolean = false): Modifier = if (!LocalLit.current) this else LocalCascade.current.let { cascade -> drawBehind {
    // Lifting away between games and apps: the shadow fades as the pieces leave the surface.
    val away = cascade?.island() ?: 0f
    if (away >= 1f) return@drawBehind
    val w = size.width * (if (lifted) 0.96f else 0.84f)
    val h = size.height * (if (lifted) 0.22f else 0.16f)
    val c = Offset(size.width / 2f, size.height * (if (lifted) 1.06f else 0.98f))
    scale(1f, h / w, pivot = c) {
        drawCircle(Brush.radialGradient(0f to Color.Black.copy(alpha = (if (lifted) 0.62f else 0.75f) * (1f - away)), 1f to Color.Transparent, center = c, radius = w / 2f), radius = w / 2f, center = c)
    }
} }

/**
 * The gloss on piece [i] of screen [key], turned toward the light: the shine sits on the side
 * facing the game you're on, brightest near it and fainter further away, so it slides across the
 * pieces as you move (Lit only; drawn over the piece).
 */
fun Modifier.litGloss(on: Boolean, key: String, i: Int, round: Boolean = false): Modifier = if (!on) this else drawWithContent {
    drawContent()
    Lit.moved.intValue
    val me = Lit.rects["$key#$i"]
    val lamp = Lit.rect(key)
    val r = minOf(size.width, size.height) / 2f
    val c = Offset(size.width / 2f, size.height / 2f)
    // Toward the light (which hangs above the one you're on); straight up for that one itself.
    var dir = Offset(0f, -1f)
    var near = 1f
    if (me != null && lamp != null && me != lamp) {
        val d = Offset(lamp.center.x, lamp.center.y - minOf(lamp.width, lamp.height) * 0.6f) - me.center
        val len = d.getDistance().coerceAtLeast(1f)
        dir = Offset(d.x / len, d.y / len)
        near = (1f - len / 900f).coerceIn(0.25f, 1f)
    }
    val at = c + Offset(dir.x * r * 0.42f, dir.y * r * 0.48f)
    val glow = Brush.radialGradient(0f to Color.White.copy(alpha = 0.30f * near), 1f to Color.Transparent, center = at, radius = r * 0.85f)
    if (round) drawCircle(glow, radius = r, center = c)
    else drawRoundRect(glow, cornerRadius = androidx.compose.ui.geometry.CornerRadius(r * 0.2f))
}

/** The fine grain: a small tile of noise, made once. */
private val grain: ImageBitmap by lazy {
    val n = 96
    val bmp = android.graphics.Bitmap.createBitmap(n, n, android.graphics.Bitmap.Config.ARGB_8888)
    val rnd = java.util.Random(7)
    val px = IntArray(n * n) { (rnd.nextInt(16) shl 24) or 0xFFFFFF }
    bmp.setPixels(px, 0, n, 0, 0, n, n)
    bmp.asImageBitmap()
}

/**
 * [target], gliding there from where it was when the one you're on changes ([id]); straight there
 * the first time. Between changes it rides along with the piece exactly (a grid scrolling, the
 * islands zooming), so it never chases a moving target: only the leftover gap to the new piece
 * eases away.
 */
@Composable
internal fun glide(target: Offset?, size: Float, id: Any?): Pair<Offset, Float> {
    val p = remember { androidx.compose.animation.core.Animatable(1f) }
    // [0..1] the gap left when it changed, [2] the size then, [3..5] what was last drawn (x, y, size).
    val g = remember { floatArrayOf(0f, 0f, 0f, Float.NaN, 0f, 0f) }
    val last = remember { arrayOfNulls<Any>(1) }
    val pending = remember { BooleanArray(1) }
    if (target == null) return Offset.Zero to 0f
    if (id != last[0]) {
        last[0] = id
        if (g[3].isNaN()) { g[0] = 0f; g[1] = 0f; g[2] = size }
        else { g[0] = g[3] - target.x; g[1] = g[4] - target.y; g[2] = g[5] }
        pending[0] = true
    }
    androidx.compose.runtime.LaunchedEffect(id) {
        p.snapTo(0f); pending[0] = false
        p.animateTo(1f, spring(0.9f, 260f))
    }
    val k = 1f - (if (pending[0]) 0f else p.value)
    val at = Offset(target.x + g[0] * k, target.y + g[1] * k)
    val sz = size + (g[2] - size) * k
    g[3] = at.x; g[4] = at.y; g[5] = sz
    return at to sz
}

/** Where the light falls: on [center], for a piece [size] across; [wide] for a list row. */
private class Spot(val center: Offset, val size: Float, val id: String, val wide: Boolean, val tint: Color?)

/** Where the light should fall, in this box: the chosen piece that's on screen here (and which). */
@Composable
private fun rememberSpot(origin: Offset, size: Size): Spot? {
    Lit.moved.intValue // (follows it as it moves)
    val (k, r) = Lit.chosen.keys.mapNotNull { k -> Lit.rect(k)?.let { k to it.translate(-origin) } }
        .filter { (_, it) -> it.center.x in 0f..size.width && it.center.y in 0f..size.height }
        .minByOrNull { (_, it) -> (it.center - Offset(size.width / 2, size.height / 2)).getDistance() }
        ?: return null
    // Its size across (the shorter way, so a long list row gets a light its height, not its width).
    return Spot(r.center, minOf(r.width, r.height), "$k#${Lit.chosen[k]}", r.width > r.height * 3f, Lit.tints[k])
}

/** The surface and the light from above, behind everything. */
@Composable
fun LitBackdrop(modifier: Modifier = Modifier) {
    // Back in WalkThor (from a game or an app): start the light afresh where everything is now.
    val life = androidx.compose.ui.platform.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(life) {
        val watch = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) Lit.settled()
        }
        life.lifecycle.addObserver(watch)
        onDispose { life.lifecycle.removeObserver(watch) }
    }
    var origin by remember { mutableStateOf(Offset.Zero) }
    var size by remember { mutableStateOf(Size.Zero) }
    val spot = rememberSpot(origin, size)
    val (at, piece) = androidx.compose.runtime.key(Lit.swaps.intValue) { glide(spot?.center, spot?.size ?: 0f, spot?.id) }
    // Between games and apps (the islands zoom and slide), the light and shade step aside and
    // come back on the other side: they're for a screen at rest.
    val rest by androidx.compose.animation.core.animateFloatAsState(if (CloudSwap.moving.value) 0f else 1f, androidx.compose.animation.core.tween(220), label = "rest")
    // The light takes the colour of the chosen one's system (its outline), easing between them.
    val tint by androidx.compose.animation.animateColorAsState(
        (spot?.tint ?: Color(0xFFFFF0DC)).let { lerp(it, Color.White, 0.15f) },
        androidx.compose.animation.core.tween(320), label = "tint",
    )
    Box(
        modifier.fillMaxSize()
            .onGloballyPositioned { origin = it.positionInRoot(); size = Size(it.size.width.toFloat(), it.size.height.toFloat()) }
            .drawBehind {
                // True black: on the Thor's OLED, everything the light doesn't reach is off.
                drawRect(Color.Black)
                if (piece > 0f && rest > 0f && spot?.wide == true) {
                    // A list row: a soft band of the light right across the screen at the row.
                    val half = piece * 1.7f
                    val top = at.y - half
                    drawRect(
                        Brush.verticalGradient(
                            0f to Color.Transparent, 0.4f to tint.copy(alpha = 0.16f * rest),
                            0.6f to tint.copy(alpha = 0.16f * rest), 1f to Color.Transparent,
                            startY = top, endY = top + half * 2f,
                        ),
                        topLeft = Offset(0f, top), size = Size(this.size.width, half * 2f),
                    )
                } else if (piece > 0f && rest > 0f) {
                    // A halo: the system's colour shining out from behind the one you're on, close round
                    // it, with a faint wider pool beyond.
                    val c = Offset(at.x, at.y)
                    val pool = piece * 2.85f
                    scale(1f, 0.82f, pivot = c) {
                        drawCircle(
                            Brush.radialGradient(0f to tint.copy(alpha = 0.08f * rest), 1f to Color.Transparent, center = c, radius = pool),
                            radius = pool, center = c,
                        )
                    }
                    val halo = piece * 1.33f
                    scale(1f, 1.15f, pivot = c) {
                        drawCircle(
                            Brush.radialGradient(
                                0f to tint.copy(alpha = 0.55f * rest), 0.6f to tint.copy(alpha = 0.16f * rest), 1f to Color.Transparent,
                                center = c, radius = halo,
                            ),
                            radius = halo, center = c,
                        )
                    }
                }
            },
    )
}

/** The gentle shadow over everything but the one you're on, in front of the pieces. */
@Composable
fun LitShade(modifier: Modifier = Modifier) {
    var origin by remember { mutableStateOf(Offset.Zero) }
    var size by remember { mutableStateOf(Size.Zero) }
    val spot = rememberSpot(origin, size)
    val (at, piece) = androidx.compose.runtime.key(Lit.swaps.intValue) { glide(spot?.center, spot?.size ?: 0f, spot?.id) }
    // Between games and apps (the islands zoom and slide), the light and shade step aside and
    // come back on the other side: they're for a screen at rest.
    val rest by androidx.compose.animation.core.animateFloatAsState(if (CloudSwap.moving.value) 0f else 1f, androidx.compose.animation.core.tween(220), label = "rest")
    Box(
        modifier.fillMaxSize()
            .onGloballyPositioned { origin = it.positionInRoot(); size = Size(it.size.width.toFloat(), it.size.height.toFloat()) }
            .drawBehind {
                if (piece <= 0f || rest <= 0f) return@drawBehind
                if (spot?.wide == true) {
                    // A list row: the rows above and below fall into shadow, the band stays clear.
                    val h = this.size.height
                    val a0 = ((at.y - piece * 1.3f) / h).coerceIn(0.001f, 0.998f)
                    val a1 = ((at.y + piece * 1.3f) / h).coerceIn(a0 + 0.001f, 0.999f)
                    val dark = Color.Black.copy(alpha = 0.3f * rest)
                    drawRect(Brush.verticalGradient(0f to dark, a0 to Color.Transparent, a1 to Color.Transparent, 1f to dark))
                    return@drawBehind
                }
                val clear = piece * 0.9f
                val far = max(clear * 3.2f, this.size.maxDimension * 0.75f)
                drawRect(
                    Brush.radialGradient(
                        0f to Color.Transparent, clear / far to Color.Transparent, 1f to Color.Black.copy(alpha = 0.28f * rest),
                        center = at, radius = far,
                    ),
                )
            },
    )
}

/**
 * Moving between games and apps, every layout: the island you leave lifts off the surface row by
 * row from the top and fades, then the other drops in from above row by row, each landing with
 * its shadow. [progress]: 0 at rest on the surface, 1 all lifted away; [arriving] while it's the
 * island coming in. [height]: the screen's, to tell the rows apart.
 */
class Cascade(val progress: () -> Float, val arriving: () -> Boolean, val height: () -> Float, val width: () -> Float = { 0f }) {
    /** How far piece [key]#[i] is off the surface just now (0 on it, 1 gone), eased. */
    fun of(key: String, i: Int): Float {
        val p = progress()
        if (p <= 0f) return 0f
        if (p >= 1f) return 1f
        val c = Lit.rects["$key#$i"]?.center
        val y = ((c?.y ?: (height() / 2f)) / height().coerceAtLeast(1f)).coerceIn(0f, 1f)
        val x = ((c?.x ?: (width() / 2f)) / width().coerceAtLeast(1f)).coerceIn(0f, 1f)
        // Mostly top to bottom, a little left to right: a gentle diagonal sweep, so a single row
        // (the Shelf) still goes one after another rather than all at once.
        val t = 0.65f * y + 0.35f * x
        // Leaving: the top rows lift first. Arriving: the top rows land first.
        val lag = if (arriving()) 1f - t else t
        val k = ((p - lag * 0.45f) / 0.55f).coerceIn(0f, 1f)
        return k * k * (3f - 2f * k)
    }

    /** The whole island's share (for its shadows, names and the rest). */
    fun island(): Float = progress().coerceIn(0f, 1f)
}

val LocalCascade = compositionLocalOf<Cascade?> { null }

/** Piece [key]#[i] lifting off or dropping in with [c] (inside its place, so the light's spot stays put). */
fun Modifier.cascadePiece(c: Cascade?, key: String, i: Int, liftPx: Float): Modifier = if (c == null) this else
    this.then(androidx.compose.ui.Modifier.graphicsLayer {
        val k = c.of(key, i)
        if (k <= 0f) return@graphicsLayer
        translationY = -liftPx * k
        val s = 1f + 0.08f * k
        scaleX = s; scaleY = s
        alpha = 1f - k
    })
