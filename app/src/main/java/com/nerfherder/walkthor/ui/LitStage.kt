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
 * Where every game and app is on the screen, and which one you're on: each piece says so as it's
 * laid out ([litSpot]), for the light, the ring and the sounds that follow it.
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
    /** After the islands settle: catch up with where everything ended up. */
    fun settled() { moved.intValue++ }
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
